/*
 * Copyright 2026 HM Revenue & Customs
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

import org.bson.BsonDocument
import org.bson.BsonType
import org.bson.BsonValue
import org.bson.conversions.Bson
import org.mongodb.scala.SingleObservableFuture
import org.mongodb.scala.model.Filters
import uk.gov.hmrc.agentregistration.services.email.EmailRecipient
import uk.gov.hmrc.agentregistration.shared.ApplicationState.SentForRisking
import uk.gov.hmrc.agentregistration.shared.ApplicationState.SentToMinerva
import uk.gov.hmrc.agentregistration.shared.AgentApplication
import uk.gov.hmrc.agentregistration.shared.AgentApplicationId
import uk.gov.hmrc.agentregistration.shared.ApplicationReference
import uk.gov.hmrc.agentregistration.shared.BusinessType
import uk.gov.hmrc.agentregistration.shared.InternalUserId
import uk.gov.hmrc.agentregistration.shared.LinkId
import uk.gov.hmrc.agentregistration.shared.testdata.agentapplication.ExpiryTransformations.*
import uk.gov.hmrc.agentregistration.testsupport.ISpec

import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

class AgentApplicationRepoSpec
extends ISpec:

  private lazy val repo: AgentApplicationRepo = app.injector.instanceOf[AgentApplicationRepo]

  "updateManyApplicationStateByReference should set the state in all selected applications and leave others untouched" in:
    val record: AgentApplication = tdAll.agentApplicationLlp.afterDeclarationSubmitted
    val record2: AgentApplication = tdAll.agentApplicationLlp.afterDeclarationSubmitted.copy(
      _id = AgentApplicationId("agent-application-id-23456"),
      applicationReference = ApplicationReference("APPREF234"),
      internalUserId = InternalUserId("internal-user-id-23456"),
      linkId = LinkId("link-id-23456")
    )
    val record3: AgentApplication = tdAll.agentApplicationLlp.afterDeclarationSubmitted.copy(
      _id = AgentApplicationId("agent-application-id-34567"),
      applicationReference = ApplicationReference("APPREF345"),
      internalUserId = InternalUserId("internal-user-id-34567"),
      linkId = LinkId("link-id-34567")
    )
    repo.upsert(record).futureValue
    repo.upsert(record2).futureValue
    repo.upsert(record3).futureValue

    repo.findById(record.agentApplicationId).futureValue.value.applicationState shouldBe SentForRisking withClue "sanity check"

    repo.updateManyApplicationStateByReference(Seq(record.applicationReference, record2.applicationReference), SentToMinerva).futureValue

    val updatedRecord = repo.findByApplicationReference(record.applicationReference).futureValue.value
    updatedRecord.applicationState shouldBe SentToMinerva withClue "application state for record 1 should be updated"
    val updatedRecord2 = repo.findByApplicationReference(record2.applicationReference).futureValue.value
    updatedRecord2.applicationState shouldBe SentToMinerva withClue "application state for record 2 should be updated"
    val updatedRecord3 = repo.findByApplicationReference(record3.applicationReference).futureValue.value
    updatedRecord3 shouldBe record3 withClue "application state for record 3 should be untouched"

  private final case class FindTestCase(
    description: String,
    agentApplication: AgentApplication,
    expectedFound: Boolean
  )

  private final case class UpdateTestCase(
    description: String,
    agentApplication: AgentApplication,
    expectedModifiedCount: Long,
    expectedAgentApplicationAfterRun: AgentApplication
  )

  findUnsubmittedApplicationsForExpiryReminderEmailTestCases.foreach: testCase =>
    s"findUnsubmittedApplicationsForExpiryReminderEmail ${testCase.description}" in:
      repo.upsert(testCase.agentApplication).futureValue

      repo.findUnsubmittedApplicationsForExpiryReminderEmail().futureValue.contains(testCase.agentApplication) shouldBe testCase.expectedFound

  "findUnsubmittedApplicationsForExpiryReminderEmail test cases contain all business types" in:
    findUnsubmittedApplicationsForExpiryReminderEmailTestCases.map(_.agentApplication.businessType).toSet shouldBe BusinessType.values.toSet

  expireUnsubmittedApplicationsTestCases.foreach: testCase =>
    s"expireUnsubmittedApplications ${testCase.description}" in:
      repo.upsert(testCase.agentApplication).futureValue

      repo.expireUnsubmittedApplications().futureValue shouldBe testCase.expectedModifiedCount

      repo.findById(testCase.agentApplication.agentApplicationId).futureValue.value shouldBe testCase.expectedAgentApplicationAfterRun

  "expireUnsubmittedApplications test cases contain all business types" in:
    expireUnsubmittedApplicationsTestCases.map(_.agentApplication.businessType).toSet shouldBe BusinessType.values.toSet

  "expireUnsubmittedApplications returns the number of applications it expired" in:
    repo.upsert(tdAll.agentApplicationLlp.afterStarted.makeOverdue).futureValue

    repo.expireUnsubmittedApplications().futureValue shouldBe 1L
    repo.expireUnsubmittedApplications().futureValue shouldBe 0L withClue
      "a second run has nothing left to expire"

  expireFailedFixableApplicationsTestCases.foreach: testCase =>
    s"expireFailedFixableApplications ${testCase.description}" in:
      repo.upsert(testCase.agentApplication).futureValue

      repo.expireFailedFixableApplications().futureValue shouldBe testCase.expectedModifiedCount

      repo.findById(testCase.agentApplication.agentApplicationId).futureValue.value shouldBe testCase.expectedAgentApplicationAfterRun

  "expireFailedFixableApplications test cases contain all business types" in:
    expireFailedFixableApplicationsTestCases.map(_.agentApplication.businessType).toSet shouldBe BusinessType.values.toSet

  findExpiredReadyForExpiredEmailTestCases.foreach: testCase =>
    s"findExpiredReadyForExpiredEmail ${testCase.description}" in:
      repo.upsert(testCase.agentApplication).futureValue

      repo.findExpiredReadyForExpiredEmail().futureValue.contains(testCase.agentApplication) shouldBe testCase.expectedFound

  "findExpiredReadyForExpiredEmail test cases contain all business types" in:
    findExpiredReadyForExpiredEmailTestCases.map(_.agentApplication.businessType).toSet shouldBe BusinessType.values.toSet

  findExpiredReadyForDeletionEmailTestCases.foreach: testCase =>
    s"findExpiredReadyForDeletionEmail ${testCase.description}" in:
      repo.upsert(testCase.agentApplication).futureValue

      repo.findExpiredReadyForDeletionEmail().futureValue.contains(testCase.agentApplication) shouldBe testCase.expectedFound

  "findExpiredReadyForDeletionEmail test cases contain all business types" in:
    findExpiredReadyForDeletionEmailTestCases.map(_.agentApplication.businessType).toSet shouldBe BusinessType.values.toSet

  findExpiredDueForDeletionTestCases.foreach: testCase =>
    s"findExpiredDueForDeletion ${testCase.description}" in:
      repo.upsert(testCase.agentApplication).futureValue

      repo.findExpiredDueForDeletion().futureValue.contains(testCase.agentApplication) shouldBe testCase.expectedFound

  "findExpiredDueForDeletion test cases contain all business types" in:
    findExpiredDueForDeletionTestCases.map(_.agentApplication.businessType).toSet shouldBe BusinessType.values.toSet

  private final case class VerifiedEmailTestCase(
    description: String,
    agentApplication: AgentApplication,
    hasVerifiedEmailAddress: Boolean
  )

  Seq(
    VerifiedEmailTestCase(
      description = "no applicant contact details",
      agentApplication = tdAll.agentApplicationLlp.afterStarted,
      hasVerifiedEmailAddress = false
    ),
    VerifiedEmailTestCase(
      description = "an unverified applicant email address",
      agentApplication = tdAll.agentApplicationLlp.afterContactDetailsWithUnverifiedEmail,
      hasVerifiedEmailAddress = false
    ),
    VerifiedEmailTestCase(
      description = "a verified applicant email address",
      agentApplication = tdAll.agentApplicationLlp.afterContactDetailsComplete,
      hasVerifiedEmailAddress = true
    ),
    VerifiedEmailTestCase(
      description = "a verified applicant email address and an unverified agent email address",
      agentApplication = tdAll.agentApplicationLlp.afterAgentDetailsWithUnverifiedEmail,
      hasVerifiedEmailAddress = true
    ),
    VerifiedEmailTestCase(
      description = "a verified agent email address",
      agentApplication = tdAll.agentApplicationLlp.afterAgentDetailsComplete,
      hasVerifiedEmailAddress = true
    ),
    VerifiedEmailTestCase(
      description = "a verified agent email address different from the applicant email address",
      agentApplication = tdAll.agentApplicationLlp.afterAgentDetailsCompleteWithOtherAgentEmail,
      hasVerifiedEmailAddress = true
    ),
    VerifiedEmailTestCase(
      description = "an unverified applicant email address and a verified agent email address",
      agentApplication = tdAll.agentApplicationLlp.afterAgentDetailsWithUnverifiedApplicantEmail,
      hasVerifiedEmailAddress = false
    )
  ).foreach: testCase =>
    s"findExpiredReadyForExpiredEmail agrees with EmailRecipient.resolve for an application with ${testCase.description}" in:
      val expired: AgentApplication = testCase.agentApplication.makeOverdue.makeExpired
      EmailRecipient.resolve(expired).isDefined shouldBe testCase.hasVerifiedEmailAddress
      repo.upsert(expired).futureValue

      repo.findExpiredReadyForExpiredEmail().futureValue.contains(expired) shouldBe testCase.hasVerifiedEmailAddress

  // the fields the Mongo format stores as BSON Date; the records below between them carry all of them
  private val bsonDateFieldNames: Seq[String] = Seq(
    FieldNames.createdAt,
    FieldNames.applicationExpiresAt,
    FieldNames.submittedAt,
    "riskingOutcomeApplication.actualDecisionDate",
    "riskingOutcomeApplication.reSubmittedAt",
    "riskingOutcomeApplication.correctiveActionExpiryDate",
    FieldNames.postExpiryGracePeriodEndsAt,
    FieldNames.expiredAt,
    FieldNames.expiryReminderEmailSentAt,
    FieldNames.expiredEmailSentAt,
    FieldNames.deletionEmailSentAt
  )

  private val agentApplicationWithEveryEmailSent: AgentApplication =
    tdAll.agentApplicationLlp.afterStarted.makeOverdue.makeExpiredEmailSent.makeDeletionEmailSent

  private val recordsWithDates: Seq[(String, AgentApplication)] = Seq(
    "afterStarted" -> tdAll.agentApplicationLlp.afterStarted,
    "afterResubmitted" -> tdAll.agentApplicationLlp.afterResubmitted,
    "afterExpired" -> tdAll.agentApplicationLlp.afterStarted.makeOverdue.makeExpired,
    "afterDeletionEmailSent" -> agentApplicationWithEveryEmailSent
  )

  private def rawDocument(record: AgentApplication): BsonDocument =
    repo
      .collection
      .withDocumentClass[BsonDocument]()
      .find(Filters.eq(FieldNames._id, record.agentApplicationId.value))
      .headOption()
      .futureValue
      .value

  private def rawValue(
    document: BsonDocument,
    fieldName: String
  ): Option[BsonValue] =
    fieldName.split('.').foldLeft(Option[BsonValue](document)): (value, name) =>
      value.filter(_.isDocument).flatMap(parent => Option(parent.asDocument().get(name)))

  private def storedBsonDateFieldNames(record: AgentApplication): Seq[String] =
    val document: BsonDocument = rawDocument(record)
    bsonDateFieldNames.filter(fieldName => rawValue(document, fieldName).isDefined)

  recordsWithDates.foreach: (name, record) =>
    s"upsert stores every date field of $name as BSON Date, not as a string" in:
      repo.upsert(record).futureValue
      val document: BsonDocument = rawDocument(record)
      val storedFieldNames: Seq[String] = storedBsonDateFieldNames(record)

      storedFieldNames should not be empty
      storedFieldNames.foreach: fieldName =>
        withClue(s"$fieldName: "):
          rawValue(document, fieldName).value.getBsonType shouldBe BsonType.DATE_TIME

  "the records with dates between them store every date field" in:
    // the states share an _id, so each is upserted and inspected in turn
    val storedFieldNames: Set[String] =
      recordsWithDates.flatMap: (_, record) =>
        repo.upsert(record).futureValue
        storedBsonDateFieldNames(record)
      .toSet

    storedFieldNames shouldBe bsonDateFieldNames.toSet

  private final case class DateQueryCase(
    description: String,
    record: AgentApplication,
    fieldName: String,
    storedInstant: Instant
  )

  private val dateQueryCases: Seq[DateQueryCase] = Seq(
    DateQueryCase(
      description = "a started application",
      record = tdAll.agentApplicationLlp.afterStarted,
      fieldName = FieldNames.createdAt,
      storedInstant = tdAll.createdAt
    ),
    DateQueryCase(
      description = "a started application",
      record = tdAll.agentApplicationLlp.afterStarted,
      fieldName = FieldNames.applicationExpiresAt,
      storedInstant = tdAll.applicationExpiresAt
    ),
    DateQueryCase(
      description = "a submitted application",
      record = tdAll.agentApplicationLlp.afterDeclarationSubmitted,
      fieldName = FieldNames.submittedAt,
      storedInstant = tdAll.submittedAt
    ),
    DateQueryCase(
      description = "an application with a fixable outcome",
      record = tdAll.agentApplicationLlp.afterRiskingCompletedFixable,
      fieldName = "riskingOutcomeApplication.actualDecisionDate",
      storedInstant = tdAll.riskingCompletedDate.atStartOfDay(ZoneOffset.UTC).toInstant
    ),
    DateQueryCase(
      description = "an application with a fixable outcome",
      record = tdAll.agentApplicationLlp.afterRiskingCompletedFixable,
      fieldName = "riskingOutcomeApplication.correctiveActionExpiryDate",
      storedInstant = tdAll.correctiveActionExpiryDate.atStartOfDay(ZoneOffset.UTC).toInstant
    ),
    DateQueryCase(
      description = "a resubmitted application",
      record = tdAll.agentApplicationLlp.afterResubmitted,
      fieldName = "riskingOutcomeApplication.reSubmittedAt",
      storedInstant = tdAll.reSubmittedAt
    ),
    DateQueryCase(
      description = "an expired application",
      record = tdAll.agentApplicationLlp.afterStarted.makeOverdue.makeExpired,
      fieldName = FieldNames.postExpiryGracePeriodEndsAt,
      storedInstant = tdAll.postExpiryGracePeriodEndsAt
    ),
    DateQueryCase(
      description = "an expired application",
      record = tdAll.agentApplicationLlp.afterStarted.makeOverdue.makeExpired,
      fieldName = FieldNames.expiredAt,
      storedInstant = tdAll.expiredAt
    ),
    DateQueryCase(
      description = "an application sent every email",
      record = agentApplicationWithEveryEmailSent,
      fieldName = FieldNames.expiryReminderEmailSentAt,
      storedInstant = agentApplicationWithEveryEmailSent.expiryReminderEmailSentAt.value
    ),
    DateQueryCase(
      description = "an application sent every email",
      record = agentApplicationWithEveryEmailSent,
      fieldName = FieldNames.expiredEmailSentAt,
      storedInstant = agentApplicationWithEveryEmailSent.expiredEmailSentAt.value
    ),
    DateQueryCase(
      description = "an application sent every email",
      record = agentApplicationWithEveryEmailSent,
      fieldName = FieldNames.deletionEmailSentAt,
      storedInstant = agentApplicationWithEveryEmailSent.deletionEmailSentAt.value
    )
  )

  private def countWhere(filter: Bson): Long =
    repo
      .collection
      .countDocuments(filter)
      .toFuture()
      .futureValue

  dateQueryCases.foreach: dateQueryCase =>
    s"${dateQueryCase.fieldName} of ${dateQueryCase.description} can be queried with Mongo date operators" in:
      repo.upsert(dateQueryCase.record).futureValue

      countWhere(Filters.lt(dateQueryCase.fieldName, dateQueryCase.storedInstant.plusMillis(1))) shouldBe 1L withClue "a later date matches"
      countWhere(Filters.lt(dateQueryCase.fieldName, dateQueryCase.storedInstant)) shouldBe 0L withClue "the stored date itself is not less than itself"

  private lazy val findUnsubmittedApplicationsForExpiryReminderEmailTestCases: Seq[FindTestCase] = Seq(
    FindTestCase(
      description = "finds an application with a verified email address expiring within the reminder period",
      agentApplication = tdAll.agentApplicationSoleTrader.afterContactDetailsComplete.makeDueForExpiry,
      expectedFound = true
    ),
    FindTestCase(
      description = "does not find a Started application with no verified email address",
      agentApplication = tdAll.agentApplicationLimitedCompany.afterStarted.makeDueForExpiry,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a GrsDataReceived application with no verified email address",
      agentApplication = tdAll.agentApplicationGeneralPartnership.afterGrsDataReceived.makeDueForExpiry,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a SentForRisking application",
      agentApplication = tdAll.agentApplicationLlp.afterDeclarationSubmitted,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a SentToMinerva application",
      agentApplication = tdAll.agentApplicationLimitedPartnership.afterSentToMinerva,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a RiskingCompleted application",
      agentApplication = tdAll.agentApplicationScottishLimitedPartnership.afterRiskingCompletedApproved,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find an Expired application",
      agentApplication = tdAll.agentApplicationScottishPartnership.afterContactDetailsComplete.makeOverdue.makeExpired,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find an application already sent the reminder",
      agentApplication = tdAll.agentApplicationSoleTrader.afterContactDetailsComplete.makeExpiryReminderEmailSent,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find an application with 11 days left until its expiry date, too early for a reminder",
      agentApplication = tdAll.agentApplicationLimitedCompany.afterContactDetailsComplete.makeExpiringIn(Duration.ofDays(11)),
      expectedFound = false
    ),
    FindTestCase(
      description = "finds an application with 10 days left until its expiry date, when the reminder period starts",
      agentApplication = tdAll.agentApplicationGeneralPartnership.afterContactDetailsComplete.makeExpiringIn(Duration.ofDays(10)),
      expectedFound = true
    ),
    FindTestCase(
      description = "finds an application with 3 days left until its expiry date",
      agentApplication = tdAll.agentApplicationLlp.afterContactDetailsComplete.makeExpiringIn(Duration.ofDays(3)),
      expectedFound = true
    ),
    FindTestCase(
      description = "finds an application expiring now, the last moment of the reminder period",
      agentApplication = tdAll.agentApplicationLimitedPartnership.afterContactDetailsComplete.makeExpiringIn(Duration.ZERO),
      expectedFound = true
    ),
    FindTestCase(
      description = "does not find an application whose expiry date passed a second ago, too late for a reminder",
      agentApplication = tdAll.agentApplicationScottishLimitedPartnership.afterContactDetailsComplete.makeOverdueBy(Duration.ofSeconds(1)),
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find an application whose expiry date passed long ago",
      agentApplication = tdAll.agentApplicationScottishPartnership.afterContactDetailsComplete.makeLongOverdue,
      expectedFound = false
    )
  )

  private lazy val expireUnsubmittedApplicationsTestCases: Seq[UpdateTestCase] = Seq(
    UpdateTestCase(
      description = "expires a Started application whose expiry date has passed",
      agentApplication = tdAll.agentApplicationLimitedCompany.afterStarted.makeOverdue,
      expectedModifiedCount = 1L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationLimitedCompany.afterStarted.makeOverdue.makeExpired
    ),
    UpdateTestCase(
      description = "expires a GrsDataReceived application whose expiry date has passed",
      agentApplication = tdAll.agentApplicationGeneralPartnership.afterGrsDataReceived.makeOverdue,
      expectedModifiedCount = 1L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationGeneralPartnership.afterGrsDataReceived.makeOverdue.makeExpired
    ),
    UpdateTestCase(
      description = "does not expire a SentForRisking application",
      agentApplication = tdAll.agentApplicationLlp.afterDeclarationSubmitted,
      expectedModifiedCount = 0L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationLlp.afterDeclarationSubmitted
    ),
    UpdateTestCase(
      description = "does not expire a SentToMinerva application",
      agentApplication = tdAll.agentApplicationLimitedPartnership.afterSentToMinerva,
      expectedModifiedCount = 0L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationLimitedPartnership.afterSentToMinerva
    ),
    UpdateTestCase(
      description = "does not expire a RiskingCompleted application",
      agentApplication = tdAll.agentApplicationScottishLimitedPartnership.afterRiskingCompletedApproved,
      expectedModifiedCount = 0L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationScottishLimitedPartnership.afterRiskingCompletedApproved
    ),
    UpdateTestCase(
      description = "does not change an Expired application",
      agentApplication = tdAll.agentApplicationScottishPartnership.afterStarted.makeOverdue.makeExpired,
      expectedModifiedCount = 0L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationScottishPartnership.afterStarted.makeOverdue.makeExpired
    ),
    UpdateTestCase(
      description = "does not expire a Started application whose expiry date is in the future",
      agentApplication = tdAll.agentApplicationSoleTrader.afterStarted,
      expectedModifiedCount = 0L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationSoleTrader.afterStarted
    ),
    UpdateTestCase(
      description = "does not expire a GrsDataReceived application whose expiry date is in the future",
      agentApplication = tdAll.agentApplicationLimitedCompany.afterGrsDataReceived,
      expectedModifiedCount = 0L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationLimitedCompany.afterGrsDataReceived
    ),
    UpdateTestCase(
      description = "does not expire an application with 8 hours left until its expiry time",
      agentApplication = tdAll.agentApplicationGeneralPartnership.afterStarted.makeExpiringIn(Duration.ofHours(8)),
      expectedModifiedCount = 0L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationGeneralPartnership.afterStarted.makeExpiringIn(Duration.ofHours(8))
    ),
    UpdateTestCase(
      description = "expires an application whose expiry time passed 16 hours ago",
      agentApplication = tdAll.agentApplicationLlp.afterStarted.makeOverdueBy(Duration.ofHours(16)),
      expectedModifiedCount = 1L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationLlp.afterStarted.makeOverdueBy(Duration.ofHours(16)).makeExpired
    ),
    UpdateTestCase(
      description = "expires an application whose expiry time passed an hour ago",
      agentApplication = tdAll.agentApplicationLimitedPartnership.afterStarted.makeOverdueBy(Duration.ofHours(1)),
      expectedModifiedCount = 1L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationLimitedPartnership.afterStarted.makeOverdueBy(Duration.ofHours(1)).makeExpired
    )
  )

  private lazy val expireFailedFixableApplicationsTestCases: Seq[UpdateTestCase] = Seq(
    UpdateTestCase(
      description = "expires a failed fixable application due yesterday",
      agentApplication = tdAll.agentApplicationLlp.afterRiskingCompletedFixable.makeCorrectiveActionLapsed,
      expectedModifiedCount = 1L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationLlp.afterRiskingCompletedFixable.makeCorrectiveActionLapsed.makeExpired
    ),
    UpdateTestCase(
      description = "does not expire a failed fixable application due today",
      agentApplication = tdAll.agentApplicationLimitedCompany.afterRiskingCompletedFixable.makeCorrectiveActionExpiringIn(Duration.ZERO),
      expectedModifiedCount = 0L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationLimitedCompany.afterRiskingCompletedFixable.makeCorrectiveActionExpiringIn(Duration.ZERO)
    ),
    UpdateTestCase(
      description = "does not expire a failed fixable application due tomorrow",
      agentApplication = tdAll.agentApplicationGeneralPartnership.afterRiskingCompletedFixable.makeCorrectiveActionExpiringIn(Duration.ofDays(1)),
      expectedModifiedCount = 0L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationGeneralPartnership.afterRiskingCompletedFixable.makeCorrectiveActionExpiringIn(
        Duration.ofDays(1)
      )
    ),
    UpdateTestCase(
      description = "does not expire a failed non-fixable application",
      agentApplication = tdAll.agentApplicationSoleTrader.afterRiskingCompletedNonFixable.makeCorrectiveActionLapsed,
      expectedModifiedCount = 0L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationSoleTrader.afterRiskingCompletedNonFixable.makeCorrectiveActionLapsed
    ),
    UpdateTestCase(
      description = "does not expire an approved application",
      agentApplication = tdAll.agentApplicationScottishPartnership.afterRiskingCompletedApproved,
      expectedModifiedCount = 0L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationScottishPartnership.afterRiskingCompletedApproved
    ),
    UpdateTestCase(
      description = "does not expire an overdue Started application",
      agentApplication = tdAll.agentApplicationLimitedCompany.afterStarted.makeOverdue,
      expectedModifiedCount = 0L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationLimitedCompany.afterStarted.makeOverdue
    ),
    UpdateTestCase(
      description = "does not expire an overdue GrsDataReceived application",
      agentApplication = tdAll.agentApplicationGeneralPartnership.afterGrsDataReceived.makeOverdue,
      expectedModifiedCount = 0L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationGeneralPartnership.afterGrsDataReceived.makeOverdue
    ),
    UpdateTestCase(
      description = "does not expire a resubmitted SentForRisking application",
      agentApplication = tdAll.agentApplicationLimitedPartnership.afterResubmitted.makeCorrectiveActionLapsed,
      expectedModifiedCount = 0L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationLimitedPartnership.afterResubmitted.makeCorrectiveActionLapsed
    ),
    UpdateTestCase(
      description = "does not expire a resubmitted SentToMinerva application",
      agentApplication = tdAll.agentApplicationScottishLimitedPartnership.afterResubmittedSentToMinerva.makeCorrectiveActionLapsed,
      expectedModifiedCount = 0L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationScottishLimitedPartnership.afterResubmittedSentToMinerva.makeCorrectiveActionLapsed
    ),
    UpdateTestCase(
      description = "does not change an Expired application",
      agentApplication = tdAll.agentApplicationLimitedPartnership.afterRiskingCompletedFixable.makeCorrectiveActionLapsed.makeExpired,
      expectedModifiedCount = 0L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationLimitedPartnership.afterRiskingCompletedFixable.makeCorrectiveActionLapsed.makeExpired
    )
  )

  private lazy val findExpiredReadyForExpiredEmailTestCases: Seq[FindTestCase] = Seq(
    FindTestCase(
      description = "does not find a Started application",
      agentApplication = tdAll.agentApplicationGeneralPartnership.afterStarted,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a GrsDataReceived application",
      agentApplication = tdAll.agentApplicationLlp.afterGrsDataReceived,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a SentForRisking application",
      agentApplication = tdAll.agentApplicationLimitedPartnership.afterDeclarationSubmitted,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a SentToMinerva application",
      agentApplication = tdAll.agentApplicationScottishLimitedPartnership.afterSentToMinerva,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a RiskingCompleted application",
      agentApplication = tdAll.agentApplicationScottishPartnership.afterRiskingCompletedApproved,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find an unsubmitted application with a verified email address",
      agentApplication = tdAll.agentApplicationSoleTrader.afterContactDetailsComplete,
      expectedFound = false
    ),
    FindTestCase(
      description = "finds an Expired application with a verified email address still in the grace period",
      agentApplication = tdAll.agentApplicationLimitedCompany.afterContactDetailsComplete.makeOverdue.makeExpired,
      expectedFound = true
    ),
    FindTestCase(
      description = "does not find an Expired application with no verified email address",
      agentApplication = tdAll.agentApplicationGeneralPartnership.afterStarted.makeOverdue.makeExpired,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find an Expired application whose grace period has ended",
      agentApplication = tdAll.agentApplicationLlp.afterContactDetailsComplete.makeOverdue.makeExpired.makeDueForDeletion,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find an Expired application already sent the expired email",
      agentApplication = tdAll.agentApplicationLimitedPartnership.afterContactDetailsComplete.makeOverdue.makeExpiredEmailSent,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find an Expired failed fixable application",
      agentApplication = tdAll.agentApplicationScottishLimitedPartnership.afterRiskingCompletedFixable.makeCorrectiveActionLapsed.makeExpired,
      expectedFound = false
    )
  )

  private lazy val findExpiredReadyForDeletionEmailTestCases: Seq[FindTestCase] = Seq(
    FindTestCase(
      description = "does not find a Started application",
      agentApplication = tdAll.agentApplicationLimitedPartnership.afterStarted,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a GrsDataReceived application",
      agentApplication = tdAll.agentApplicationScottishLimitedPartnership.afterGrsDataReceived,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a SentForRisking application",
      agentApplication = tdAll.agentApplicationScottishPartnership.afterDeclarationSubmitted,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a SentToMinerva application",
      agentApplication = tdAll.agentApplicationSoleTrader.afterSentToMinerva,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a RiskingCompleted application",
      agentApplication = tdAll.agentApplicationLimitedCompany.afterRiskingCompletedApproved,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find an unsubmitted application with a verified email address",
      agentApplication = tdAll.agentApplicationGeneralPartnership.afterContactDetailsComplete,
      expectedFound = false
    ),
    FindTestCase(
      description = "finds an Expired application with a verified email address whose grace period has ended",
      agentApplication = tdAll.agentApplicationLlp.afterContactDetailsComplete.makeOverdue.makeExpired.makeDueForDeletion,
      expectedFound = true
    ),
    FindTestCase(
      description = "finds an Expired failed fixable application past its grace period",
      agentApplication = tdAll.agentApplicationGeneralPartnership.afterRiskingCompletedFixable.makeCorrectiveActionLapsed.makeExpired.makeDueForDeletion,
      expectedFound = true
    ),
    FindTestCase(
      description = "does not find an Expired application with no verified email address",
      agentApplication = tdAll.agentApplicationLimitedPartnership.afterStarted.makeOverdue.makeExpired.makeDueForDeletion,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find an Expired application still in the grace period",
      agentApplication = tdAll.agentApplicationScottishLimitedPartnership.afterContactDetailsComplete.makeOverdue.makeExpired,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find an Expired application already sent the deletion email",
      agentApplication = tdAll.agentApplicationScottishPartnership.afterContactDetailsComplete.makeOverdue.makeExpiredEmailSent.makeDeletionEmailSent,
      expectedFound = false
    )
  )

  private lazy val findExpiredDueForDeletionTestCases: Seq[FindTestCase] = Seq(
    FindTestCase(
      description = "does not find a Started application",
      agentApplication = tdAll.agentApplicationScottishLimitedPartnership.afterStarted,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a GrsDataReceived application",
      agentApplication = tdAll.agentApplicationScottishPartnership.afterGrsDataReceived,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a SentForRisking application",
      agentApplication = tdAll.agentApplicationSoleTrader.afterDeclarationSubmitted,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a SentToMinerva application",
      agentApplication = tdAll.agentApplicationLimitedCompany.afterSentToMinerva,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a RiskingCompleted application",
      agentApplication = tdAll.agentApplicationGeneralPartnership.afterRiskingCompletedApproved,
      expectedFound = false
    ),
    FindTestCase(
      description = "finds an Expired application sent the deletion email",
      agentApplication = tdAll.agentApplicationLlp.afterContactDetailsComplete.makeOverdue.makeExpiredEmailSent.makeDeletionEmailSent,
      expectedFound = true
    ),
    FindTestCase(
      description = "finds an Expired application with no verified email address whose grace period has ended",
      agentApplication = tdAll.agentApplicationLimitedPartnership.afterStarted.makeOverdue.makeExpired.makeDueForDeletion,
      expectedFound = true
    ),
    FindTestCase(
      description = "finds an Expired application with a verified email address not yet sent the deletion email",
      agentApplication = tdAll.agentApplicationScottishLimitedPartnership.afterContactDetailsComplete.makeOverdue.makeExpiredEmailSent.makeDueForDeletion,
      expectedFound = true
    ),
    FindTestCase(
      description = "does not find an Expired application still in the grace period",
      agentApplication = tdAll.agentApplicationScottishPartnership.afterStarted.makeOverdue.makeExpired,
      expectedFound = false
    ),
    FindTestCase(
      description = "finds an Expired failed fixable application past its grace period",
      agentApplication = tdAll.agentApplicationSoleTrader.afterRiskingCompletedFixable.makeCorrectiveActionLapsed.makeExpired.makeDueForDeletion,
      expectedFound = true
    ),
    FindTestCase(
      description = "does not find an Expired failed fixable application in its grace period",
      agentApplication = tdAll.agentApplicationLimitedCompany.afterRiskingCompletedFixable.makeCorrectiveActionLapsed.makeExpired,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a RiskingCompleted application failed non-fixable before its corrective action expiry date",
      agentApplication = tdAll.agentApplicationLlp.afterRiskingCompletedNonFixable,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a RiskingCompleted application failed fixable",
      agentApplication = tdAll.agentApplicationLlp.afterRiskingCompletedFixable.makeCorrectiveActionLapsed,
      expectedFound = false
    ),
    FindTestCase(
      description = "finds a SoleTrader RiskingCompleted application failed non-fixable whose corrective action expiry date has lapsed",
      agentApplication = tdAll.agentApplicationSoleTrader.afterRiskingCompletedNonFixable.makeCorrectiveActionLapsed,
      expectedFound = true
    ),
    FindTestCase(
      description = "finds a LimitedCompany RiskingCompleted application failed non-fixable whose corrective action expiry date has lapsed",
      agentApplication = tdAll.agentApplicationLimitedCompany.afterRiskingCompletedNonFixable.makeCorrectiveActionLapsed,
      expectedFound = true
    ),
    FindTestCase(
      description = "finds a GeneralPartnership RiskingCompleted application failed non-fixable whose corrective action expiry date has lapsed",
      agentApplication = tdAll.agentApplicationGeneralPartnership.afterRiskingCompletedNonFixable.makeCorrectiveActionLapsed,
      expectedFound = true
    ),
    FindTestCase(
      description = "finds a LimitedPartnership RiskingCompleted application failed non-fixable whose corrective action expiry date has lapsed",
      agentApplication = tdAll.agentApplicationLimitedPartnership.afterRiskingCompletedNonFixable.makeCorrectiveActionLapsed,
      expectedFound = true
    ),
    FindTestCase(
      description = "finds a ScottishLimitedPartnership RiskingCompleted application failed non-fixable whose corrective action expiry date has lapsed",
      agentApplication = tdAll.agentApplicationScottishLimitedPartnership.afterRiskingCompletedNonFixable.makeCorrectiveActionLapsed,
      expectedFound = true
    ),
    FindTestCase(
      description = "finds a ScottishPartnership RiskingCompleted application failed non-fixable whose corrective action expiry date has lapsed",
      agentApplication = tdAll.agentApplicationScottishPartnership.afterRiskingCompletedNonFixable.makeCorrectiveActionLapsed,
      expectedFound = true
    ),
    FindTestCase(
      description = "finds a LimitedLiabilityPartnership RiskingCompleted application failed non-fixable whose corrective action expiry date has lapsed",
      agentApplication = tdAll.agentApplicationLlp.afterRiskingCompletedNonFixable.makeCorrectiveActionLapsed,
      expectedFound = true
    )
  )
