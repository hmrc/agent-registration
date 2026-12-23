/*
 * Copyright 2025 HM Revenue & Customs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package uk.gov.hmrc.agentregistration.repository

import org.bson.conversions.Bson
import org.mongodb.scala.bson.BsonDateTime
import org.mongodb.scala.model.Filters
import org.mongodb.scala.model.IndexModel
import org.mongodb.scala.model.IndexOptions
import org.mongodb.scala.model.Indexes
import org.mongodb.scala.model.Updates
import uk.gov.hmrc.agentregistration.config.AppConfig
import uk.gov.hmrc.agentregistration.crypto.AgentApplicationMongoFormats
import uk.gov.hmrc.agentregistration.crypto.Hasher
import uk.gov.hmrc.agentregistration.repository.Repo.IdExtractor
import uk.gov.hmrc.agentregistration.repository.Repo.IdString
import uk.gov.hmrc.agentregistration.shared.AgentApplication
import uk.gov.hmrc.agentregistration.shared.AgentApplicationId
import uk.gov.hmrc.agentregistration.shared.ApplicationReference
import uk.gov.hmrc.agentregistration.shared.ApplicationState
import uk.gov.hmrc.agentregistration.shared.InternalUserId
import uk.gov.hmrc.agentregistration.shared.LinkId
import uk.gov.hmrc.agentregistration.shared.util.InstantExtensions.toLocalDate
import uk.gov.hmrc.mongo.MongoComponent
import uk.gov.hmrc.mongo.play.json.Codecs

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import scala.concurrent.ExecutionContext
import scala.concurrent.Future
import scala.jdk.DurationConverters.*
import AgentApplicationRepoHelp.given
import uk.gov.hmrc.agentregistration.shared.risking.RiskingOutcome

@Singleton
final class AgentApplicationRepo @Inject() (
  mongoComponent: MongoComponent,
  agentApplicationMongoFormats: AgentApplicationMongoFormats,
  hasher: Hasher,
  clock: Clock,
  appConfig: AppConfig
)(using ec: ExecutionContext)
extends Repo[AgentApplicationId, AgentApplication](
  collectionName = AgentApplicationRepo.collectionName,
  mongoComponent = mongoComponent,
  indexes = AgentApplicationRepoHelp.indexes,
  extraCodecs = Seq(Codecs.playFormatCodec(agentApplicationMongoFormats.encryptingFormat)),
  replaceIndexes = true
)(using domainFormat = agentApplicationMongoFormats.encryptingFormat):

  override lazy val requiresTtlIndex: Boolean = false

  def findByInternalUserId(internalUserId: InternalUserId): Future[Option[AgentApplication]] = collection
    .find(
      filter = Filters.eq(FieldNames.internalUserIdHash, hasher.hash(internalUserId.value))
    )
    .headOption()

  def findByLinkId(linkId: LinkId): Future[Option[AgentApplication]] = collection
    .find(
      filter = Filters.eq(FieldNames.linkId, linkId.value)
    )
    .headOption()

  def findByApplicationReference(applicationReference: ApplicationReference): Future[Option[AgentApplication]] = collection
    .find(
      filter = Filters.eq(FieldNames.applicationReference, applicationReference.value)
    )
    .headOption()

  def updateManyApplicationStateByReference(
    applicationReferences: Seq[ApplicationReference],
    applicationState: ApplicationState
  ): Future[Unit] = collection
    .updateMany(
      filter = Filters.in(FieldNames.applicationReference, applicationReferences.map(_.value)*),
      update = Updates.set(FieldNames.applicationState, applicationState.toString)
    )
    .toFuture()
    .map(_ => ())

  def expireUnsubmittedApplications(): Future[Seq[ApplicationReference]] =
    val today: LocalDate = Instant.now(clock).toLocalDate
    expireApplications(
      filter = Filters.and(
        Filters.in(
          FieldNames.applicationState,
          ApplicationState.Started.toString,
          ApplicationState.GrsDataReceived.toString
        ),
        isBefore(FieldNames.applicationExpiresAt, today)
      )
    )

  def expireFailedFixableApplications(): Future[Seq[ApplicationReference]] =
    val today: LocalDate = Instant.now(clock).toLocalDate
    expireApplications(
      filter = Filters.and(
        Filters.eq(FieldNames.applicationState, ApplicationState.RiskingCompleted.toString),
        Filters.eq(FieldNames.riskingOutcomeApplicationOutcome, RiskingOutcome.FailedFixable.toString),
        isBefore(FieldNames.riskingOutcomeApplicationCorrectiveActionExpiryDate, today)
      )
    )

  private def expireApplications(filter: Bson): Future[Seq[ApplicationReference]] =
    val now: Instant = Instant.now(clock)
    val postExpiryGracePeriodEndsAt: Instant = now.plus(appConfig.postExpiryGracePeriod.toJava)
    collection
      .find(filter)
      .toFuture()
      .flatMap: applications =>
        val applicationReferences: Seq[ApplicationReference] = applications.map(_.applicationReference)
        collection
          .updateMany(
            filter = Filters.in(FieldNames.applicationReference, applicationReferences.map(_.value)*),
            update = Updates.combine(
              Updates.set(FieldNames.applicationState, ApplicationState.Expired.toString),
              Updates.set(FieldNames.expiredAt, BsonDateTime(now.toEpochMilli)),
              Updates.set(FieldNames.postExpiryGracePeriodEndsAt, BsonDateTime(postExpiryGracePeriodEndsAt.toEpochMilli)),
              Updates.unset(FieldNames.applicationExpiresAt)
            )
          )
          .toFuture()
          .map(_ => applicationReferences)

  def findUnsubmittedForExpiryReminderEmail(): Future[Seq[AgentApplication]] =
    val today: LocalDate = Instant.now(clock).toLocalDate
    val lastDayOfReminderPeriod: LocalDate = today.plusDays(appConfig.expiryReminderPeriod.toDays)
    collection
      .find(
        filter = Filters.and(
          Filters.in(
            FieldNames.applicationState,
            ApplicationState.Started.toString,
            ApplicationState.GrsDataReceived.toString
          ),
          isOnOrAfter(FieldNames.applicationExpiresAt, today),
          isOnOrBefore(FieldNames.applicationExpiresAt, lastDayOfReminderPeriod),
          Filters.exists(FieldNames.expiryReminderEmailSentAt, false),
          hasVerifiedEmailAddress
        )
      )
      .toFuture()

  def findFailedFixableForExpiryReminderEmail(): Future[Seq[AgentApplication]] =
    val today: LocalDate = Instant.now(clock).toLocalDate
    val lastDayOfReminderPeriod: LocalDate = today.plusDays(appConfig.expiryReminderPeriod.toDays)
    collection
      .find(
        filter = Filters.and(
          Filters.eq(FieldNames.applicationState, ApplicationState.RiskingCompleted.toString),
          Filters.eq(FieldNames.riskingOutcomeApplicationOutcome, RiskingOutcome.FailedFixable.toString),
          isOnOrAfter(FieldNames.riskingOutcomeApplicationCorrectiveActionExpiryDate, today),
          isOnOrBefore(FieldNames.riskingOutcomeApplicationCorrectiveActionExpiryDate, lastDayOfReminderPeriod),
          Filters.exists(FieldNames.expiryReminderEmailSentAt, false),
          hasVerifiedEmailAddress
        )
      )
      .toFuture()

  def findUnsubmittedForExpiredEmail(): Future[Seq[AgentApplication]] =
    val today: LocalDate = Instant.now(clock).toLocalDate
    collection
      .find(
        filter = Filters.and(
          Filters.eq(FieldNames.applicationState, ApplicationState.Expired.toString),
          Filters.exists(FieldNames.submittedAt, false),
          isAfter(FieldNames.postExpiryGracePeriodEndsAt, today),
          Filters.exists(FieldNames.expiredEmailSentAt, false),
          hasVerifiedEmailAddress
        )
      )
      .toFuture()

  def findFailedFixableForExpiredEmail(): Future[Seq[AgentApplication]] =
    val today: LocalDate = Instant.now(clock).toLocalDate
    collection
      .find(
        filter = Filters.and(
          Filters.eq(FieldNames.applicationState, ApplicationState.Expired.toString),
          Filters.eq(FieldNames.riskingOutcomeApplicationOutcome, RiskingOutcome.FailedFixable.toString),
          isAfter(FieldNames.postExpiryGracePeriodEndsAt, today),
          Filters.exists(FieldNames.expiredEmailSentAt, false),
          hasVerifiedEmailAddress
        )
      )
      .toFuture()

  def findUnsubmittedForDeletionEmail(): Future[Seq[AgentApplication]] =
    val today: LocalDate = Instant.now(clock).toLocalDate
    collection
      .find(
        filter = Filters.and(
          Filters.eq(FieldNames.applicationState, ApplicationState.Expired.toString),
          Filters.exists(FieldNames.submittedAt, false),
          isOnOrBefore(FieldNames.postExpiryGracePeriodEndsAt, today),
          Filters.exists(FieldNames.deletionEmailSentAt, false),
          hasVerifiedEmailAddress
        )
      )
      .toFuture()

  def findExpiredDueForDeletion(): Future[Seq[AgentApplication]] =
    val today: LocalDate = Instant.now(clock).toLocalDate
    collection
      .find(
        filter = Filters.or(
          Filters.and(
            Filters.eq(FieldNames.applicationState, ApplicationState.Expired.toString),
            isOnOrBefore(FieldNames.postExpiryGracePeriodEndsAt, today)
          ),
          Filters.and(
            Filters.eq(FieldNames.applicationState, ApplicationState.RiskingCompleted.toString),
            Filters.eq(FieldNames.riskingOutcomeApplicationOutcome, RiskingOutcome.FailedNonFixable.toString),
            isOnOrBefore(FieldNames.riskingOutcomeApplicationCorrectiveActionExpiryDate, today)
          )
        )
      )
      .toFuture()

  private val hasVerifiedEmailAddress: Bson = Filters.eq(FieldNames.applicantEmailAddressIsVerified, true)

  private def isBefore(
    fieldName: String,
    date: LocalDate
  ): Bson = Filters.lt(fieldName, startOfDay(date))

  private def isOnOrBefore(
    fieldName: String,
    date: LocalDate
  ): Bson = Filters.lt(fieldName, startOfDay(date.plusDays(1)))

  private def isAfter(
    fieldName: String,
    date: LocalDate
  ): Bson = Filters.gte(fieldName, startOfDay(date.plusDays(1)))

  private def isOnOrAfter(
    fieldName: String,
    date: LocalDate
  ): Bson = Filters.gte(fieldName, startOfDay(date))

  private def startOfDay(date: LocalDate): BsonDateTime = BsonDateTime(date.atStartOfDay(AppConfig.zoneId).toInstant.toEpochMilli)

object AgentApplicationRepo:
  val collectionName = "agent-application"

// when named it AgentApplicationRepo, Scala 3 compiler complains
// about cyclic reference error during compilation ...
object AgentApplicationRepoHelp:

  given IdString[AgentApplicationId] =
    new IdString[AgentApplicationId]:
      override def idString(i: AgentApplicationId): String = i.value

  given IdExtractor[AgentApplication, AgentApplicationId] =
    new IdExtractor[AgentApplication, AgentApplicationId]:
      override def id(agentApplication: AgentApplication): AgentApplicationId = agentApplication.agentApplicationId

  val indexes: Seq[IndexModel] = Seq(
    IndexModel(
      keys = Indexes.ascending(FieldNames.internalUserIdHash),
      IndexOptions()
        .unique(true)
        .name(FieldNames.internalUserIdHash)
    ),
    IndexModel(
      keys = Indexes.ascending(FieldNames.linkId),
      IndexOptions()
        .unique(true)
        .name(FieldNames.linkId)
    ),
    IndexModel(
      keys = Indexes.ascending(FieldNames.applicationReference),
      IndexOptions()
        .unique(true)
        .name(FieldNames.applicationReference)
    ),
    IndexModel(
      keys = Indexes.ascending(
        FieldNames.applicationState,
        FieldNames.applicationExpiresAt
      ),
      IndexOptions()
        .name("applicationState_applicationExpiresAt_index")
    ),
    IndexModel(
      keys = Indexes.ascending(
        FieldNames.applicationState,
        FieldNames.postExpiryGracePeriodEndsAt
      ),
      IndexOptions()
        .name("applicationState_postExpiryGracePeriodEndsAt_index")
    )
  )
