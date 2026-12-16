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

package uk.gov.hmrc.agentregistration.shared.testdata.agentapplication

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import uk.gov.hmrc.agentregistration.shared.AgentApplication
import uk.gov.hmrc.agentregistration.shared.AgentApplicationLlp
import uk.gov.hmrc.agentregistration.shared.AgentApplicationSoleTrader
import uk.gov.hmrc.agentregistration.shared.ApplicationState
import uk.gov.hmrc.agentregistration.shared.ApplicationState.*
import uk.gov.hmrc.agentregistration.shared.BusinessType
import uk.gov.hmrc.agentregistration.shared.risking.RiskingOutcomeApplication
import uk.gov.hmrc.agentregistration.shared.testdata.agentapplication.ExpiryTransformations.*
import uk.gov.hmrc.agentregistration.testsupport.UnitSpec
import uk.gov.hmrc.agentregistration.testsupport.testdata.TdAll

class ExpiryTransformationsSpec
extends UnitSpec:

  "the applications having an expiry date are a Started and a GrsDataReceived application of every business type" in:
    agentApplicationsHavingExpiryDate.map(havingExpiryDate => (havingExpiryDate.businessType, havingExpiryDate.applicationState)).toSet shouldBe
      BusinessType.values.flatMap(businessType => Seq((businessType, Started), (businessType, GrsDataReceived))).toSet

  "makeExpiringIn sets the expiry date the given time ahead of now" in:
    val timeLeft: Duration = Duration.ofDays(3)

    agentApplicationsHavingExpiryDate.foreach: havingExpiryDate =>
      withClue(s"businessType=${havingExpiryDate.businessType} state=${havingExpiryDate.applicationState}: "):
        val expiringIn3Days: AgentApplication = havingExpiryDate.makeExpiringIn(timeLeft)
        val expiresAt: Instant = now.plus(timeLeft)
        expiringIn3Days.applicationExpiresAt.value shouldBe expiresAt
        expiringIn3Days.createdAt shouldBe expiresAt.minus(daysToSubmitApplication)
        expiringIn3Days.applicationState shouldBe havingExpiryDate.applicationState

  "makeExpiringIn accepts no time left, an application expiring now" in:
    agentApplicationsHavingExpiryDate.foreach: havingExpiryDate =>
      withClue(s"businessType=${havingExpiryDate.businessType} state=${havingExpiryDate.applicationState}: "):
        havingExpiryDate.makeExpiringIn(Duration.ZERO).applicationExpiresAt.value shouldBe now

  "makeExpiringIn refuses a negative time left" in:
    agentApplicationsHavingExpiryDate.foreach: havingExpiryDate =>
      withClue(s"businessType=${havingExpiryDate.businessType} state=${havingExpiryDate.applicationState}: "):
        refusalMessage(havingExpiryDate.makeExpiringIn(Duration.ofSeconds(-1))) should include("cannot be negative")

  "makeExpiringIn works only for Started and GrsDataReceived applications, the ones having an expiry date" in:
    val refusal: String = "still has a deadline"
    val timeLeft: Duration = Duration.ofDays(3)

    ApplicationState.values.foreach: state =>
      withClue(s"state=$state: "):
        state match
          case Started => tdAll.agentApplicationLlp.afterStarted.makeExpiringIn(timeLeft).applicationState shouldBe Started
          case GrsDataReceived => tdAll.agentApplicationLlp.afterGrsDataReceived.makeExpiringIn(timeLeft).applicationState shouldBe GrsDataReceived
          case SentForRisking => refusalMessage(tdAll.agentApplicationLlp.afterDeclarationSubmitted.makeExpiringIn(timeLeft)) should include(refusal)
          case SentToMinerva => refusalMessage(tdAll.agentApplicationLlp.afterSentToMinerva.makeExpiringIn(timeLeft)) should include(refusal)
          case RiskingCompleted => refusalMessage(tdAll.agentApplicationLlp.afterRiskingCompletedApproved.makeExpiringIn(timeLeft)) should include(refusal)
          case Expired => refusalMessage(tdAll.agentApplicationLlp.afterStarted.makeOverdue.makeExpired.makeExpiringIn(timeLeft)) should include(refusal)

  "makeDueForExpiry sets the expiry date the reminder period ahead, so the reminder job picks the application up" in:
    agentApplicationsHavingExpiryDate.foreach: havingExpiryDate =>
      withClue(s"businessType=${havingExpiryDate.businessType} state=${havingExpiryDate.applicationState}: "):
        val dueForExpiry: AgentApplication = havingExpiryDate.makeDueForExpiry
        val expiresAt: Instant = now.plus(expiryReminderPeriod)
        dueForExpiry.applicationExpiresAt.value shouldBe expiresAt
        dueForExpiry.createdAt shouldBe expiresAt.minus(daysToSubmitApplication)
        dueForExpiry.applicationState shouldBe havingExpiryDate.applicationState

  "makeDueForExpiry works only for Started and GrsDataReceived applications, the ones having an expiry date" in:
    val refusal: String = "still has a deadline"

    ApplicationState.values.foreach: state =>
      withClue(s"state=$state: "):
        state match
          case Started => tdAll.agentApplicationLlp.afterStarted.makeDueForExpiry.applicationState shouldBe Started
          case GrsDataReceived => tdAll.agentApplicationLlp.afterGrsDataReceived.makeDueForExpiry.applicationState shouldBe GrsDataReceived
          case SentForRisking => refusalMessage(tdAll.agentApplicationLlp.afterDeclarationSubmitted.makeDueForExpiry) should include(refusal)
          case SentToMinerva => refusalMessage(tdAll.agentApplicationLlp.afterSentToMinerva.makeDueForExpiry) should include(refusal)
          case RiskingCompleted => refusalMessage(tdAll.agentApplicationLlp.afterRiskingCompletedApproved.makeDueForExpiry) should include(refusal)
          case Expired => refusalMessage(tdAll.agentApplicationLlp.afterStarted.makeOverdue.makeExpired.makeDueForExpiry) should include(refusal)

  "makeExpiryReminderEmailSent is due for expiry with the reminder sent now" in:
    agentApplicationsHavingExpiryDate.foreach: havingExpiryDate =>
      withClue(s"businessType=${havingExpiryDate.businessType} state=${havingExpiryDate.applicationState}: "):
        val expiryReminderEmailSent: AgentApplication = havingExpiryDate.makeExpiryReminderEmailSent
        val expiresAt: Instant = now.plus(expiryReminderPeriod)
        expiryReminderEmailSent.applicationExpiresAt.value shouldBe expiresAt
        expiryReminderEmailSent.createdAt shouldBe expiresAt.minus(daysToSubmitApplication)
        expiryReminderEmailSent.expiryReminderEmailSentAt.value shouldBe now
        expiryReminderEmailSent.applicationState shouldBe havingExpiryDate.applicationState

  "makeExpiryReminderEmailSent works only for Started and GrsDataReceived applications, the ones having an expiry date" in:
    val refusal: String = "still has a deadline"

    ApplicationState.values.foreach: state =>
      withClue(s"state=$state: "):
        state match
          case Started => tdAll.agentApplicationLlp.afterStarted.makeExpiryReminderEmailSent.applicationState shouldBe Started
          case GrsDataReceived => tdAll.agentApplicationLlp.afterGrsDataReceived.makeExpiryReminderEmailSent.applicationState shouldBe GrsDataReceived
          case SentForRisking => refusalMessage(tdAll.agentApplicationLlp.afterDeclarationSubmitted.makeExpiryReminderEmailSent) should include(refusal)
          case SentToMinerva => refusalMessage(tdAll.agentApplicationLlp.afterSentToMinerva.makeExpiryReminderEmailSent) should include(refusal)
          case RiskingCompleted => refusalMessage(tdAll.agentApplicationLlp.afterRiskingCompletedApproved.makeExpiryReminderEmailSent) should include(refusal)
          case Expired => refusalMessage(tdAll.agentApplicationLlp.afterStarted.makeOverdue.makeExpired.makeExpiryReminderEmailSent) should include(refusal)

  "makeOverdueBy sets the expiry date the given time in the past, with no reminder sent" in:
    val overdueBy: Duration = Duration.ofSeconds(1)

    agentApplicationsHavingExpiryDate.foreach: havingExpiryDate =>
      withClue(s"businessType=${havingExpiryDate.businessType} state=${havingExpiryDate.applicationState}: "):
        val overdue: AgentApplication = havingExpiryDate.makeOverdueBy(overdueBy)
        val expiresAt: Instant = now.minus(overdueBy)
        overdue.applicationExpiresAt.value shouldBe expiresAt
        overdue.createdAt shouldBe expiresAt.minus(daysToSubmitApplication)
        overdue.expiryReminderEmailSentAt shouldBe None
        overdue.applicationState shouldBe havingExpiryDate.applicationState

  "makeOverdueBy moves a reminder already sent back to the start of the reminder period" in:
    val overdueBy: Duration = Duration.ofSeconds(1)

    agentApplicationsHavingExpiryDate.foreach: havingExpiryDate =>
      withClue(s"businessType=${havingExpiryDate.businessType} state=${havingExpiryDate.applicationState}: "):
        val overdue: AgentApplication = havingExpiryDate.makeExpiryReminderEmailSent.makeOverdueBy(overdueBy)
        overdue.expiryReminderEmailSentAt.value shouldBe now.minus(overdueBy).minus(expiryReminderPeriod)

  "makeOverdueBy refuses a time that is not positive" in:
    agentApplicationsHavingExpiryDate.foreach: havingExpiryDate =>
      withClue(s"businessType=${havingExpiryDate.businessType} state=${havingExpiryDate.applicationState}: "):
        refusalMessage(havingExpiryDate.makeOverdueBy(Duration.ZERO)) should include("has to be positive")
        refusalMessage(havingExpiryDate.makeOverdueBy(Duration.ofSeconds(-1))) should include("has to be positive")

  "makeOverdueBy works only for Started and GrsDataReceived applications, the ones having an expiry date" in:
    val refusal: String = "still has a deadline"
    val overdueBy: Duration = Duration.ofSeconds(1)

    ApplicationState.values.foreach: state =>
      withClue(s"state=$state: "):
        state match
          case Started => tdAll.agentApplicationLlp.afterStarted.makeOverdueBy(overdueBy).applicationState shouldBe Started
          case GrsDataReceived => tdAll.agentApplicationLlp.afterGrsDataReceived.makeOverdueBy(overdueBy).applicationState shouldBe GrsDataReceived
          case SentForRisking => refusalMessage(tdAll.agentApplicationLlp.afterDeclarationSubmitted.makeOverdueBy(overdueBy)) should include(refusal)
          case SentToMinerva => refusalMessage(tdAll.agentApplicationLlp.afterSentToMinerva.makeOverdueBy(overdueBy)) should include(refusal)
          case RiskingCompleted => refusalMessage(tdAll.agentApplicationLlp.afterRiskingCompletedApproved.makeOverdueBy(overdueBy)) should include(refusal)
          case Expired => refusalMessage(tdAll.agentApplicationLlp.afterStarted.makeOverdue.makeExpired.makeOverdueBy(overdueBy)) should include(refusal)

  "makeOverdue sets the expiry date in the past, so the expiry job picks the application up, with the reminder already sent" in:
    agentApplicationsHavingExpiryDate.foreach: havingExpiryDate =>
      withClue(s"businessType=${havingExpiryDate.businessType} state=${havingExpiryDate.applicationState}: "):
        val overdue: AgentApplication = havingExpiryDate.makeOverdue
        val expiresAt: Instant = overdue.applicationExpiresAt.value
        expiresAt should be < now
        overdue.createdAt shouldBe expiresAt.minus(daysToSubmitApplication)
        overdue.expiryReminderEmailSentAt.value shouldBe expiresAt.minus(expiryReminderPeriod)
        overdue.applicationState shouldBe havingExpiryDate.applicationState

  "makeOverdue works only for Started and GrsDataReceived applications, the ones having an expiry date" in:
    val refusal: String = "still has a deadline"

    ApplicationState.values.foreach: state =>
      withClue(s"state=$state: "):
        state match
          case Started => tdAll.agentApplicationLlp.afterStarted.makeOverdue.applicationState shouldBe Started
          case GrsDataReceived => tdAll.agentApplicationLlp.afterGrsDataReceived.makeOverdue.applicationState shouldBe GrsDataReceived
          case SentForRisking => refusalMessage(tdAll.agentApplicationLlp.afterDeclarationSubmitted.makeOverdue) should include(refusal)
          case SentToMinerva => refusalMessage(tdAll.agentApplicationLlp.afterSentToMinerva.makeOverdue) should include(refusal)
          case RiskingCompleted => refusalMessage(tdAll.agentApplicationLlp.afterRiskingCompletedApproved.makeOverdue) should include(refusal)
          case Expired => refusalMessage(tdAll.agentApplicationLlp.afterStarted.makeOverdue.makeExpired.makeOverdue) should include(refusal)

  "makeLongOverdue sets the expiry date further back than the grace period, with no reminder sent" in:
    agentApplicationsHavingExpiryDate.foreach: havingExpiryDate =>
      withClue(s"businessType=${havingExpiryDate.businessType} state=${havingExpiryDate.applicationState}: "):
        val longOverdue: AgentApplication = havingExpiryDate.makeLongOverdue
        val expiresAt: Instant = longOverdue.applicationExpiresAt.value
        Duration.between(expiresAt, now) should be > postExpiryGracePeriod
        longOverdue.createdAt shouldBe expiresAt.minus(daysToSubmitApplication)
        longOverdue.expiryReminderEmailSentAt shouldBe None
        longOverdue.applicationState shouldBe havingExpiryDate.applicationState

  "makeLongOverdue works only for Started and GrsDataReceived applications, the ones having an expiry date" in:
    val refusal: String = "still has a deadline"

    ApplicationState.values.foreach: state =>
      withClue(s"state=$state: "):
        state match
          case Started => tdAll.agentApplicationLlp.afterStarted.makeLongOverdue.applicationState shouldBe Started
          case GrsDataReceived => tdAll.agentApplicationLlp.afterGrsDataReceived.makeLongOverdue.applicationState shouldBe GrsDataReceived
          case SentForRisking => refusalMessage(tdAll.agentApplicationLlp.afterDeclarationSubmitted.makeLongOverdue) should include(refusal)
          case SentToMinerva => refusalMessage(tdAll.agentApplicationLlp.afterSentToMinerva.makeLongOverdue) should include(refusal)
          case RiskingCompleted => refusalMessage(tdAll.agentApplicationLlp.afterRiskingCompletedApproved.makeLongOverdue) should include(refusal)
          case Expired => refusalMessage(tdAll.agentApplicationLlp.afterStarted.makeOverdue.makeExpired.makeLongOverdue) should include(refusal)

  "makeExpired clears the expiry date, sets expiredAt to now and starts the grace period, keeping the reminder" in:
    agentApplicationsHavingExpiryDate.foreach: havingExpiryDate =>
      withClue(s"businessType=${havingExpiryDate.businessType} state=${havingExpiryDate.applicationState}: "):
        val expired: AgentApplication = havingExpiryDate.makeOverdue.makeExpired
        val deadline: Instant = expired.createdAt.plus(daysToSubmitApplication)
        expired.applicationState shouldBe ApplicationState.Expired
        expired.applicationExpiresAt shouldBe None
        expired.expiredAt.value shouldBe now
        expired.postExpiryGracePeriodEndsAt.value shouldBe now.plus(postExpiryGracePeriod)
        expired.expiryReminderEmailSentAt.value shouldBe deadline.minus(expiryReminderPeriod)

  "makeExpired gives a long overdue application the whole grace period" in:
    agentApplicationsHavingExpiryDate.foreach: havingExpiryDate =>
      withClue(s"businessType=${havingExpiryDate.businessType} state=${havingExpiryDate.applicationState}: "):
        val expired: AgentApplication = havingExpiryDate.makeLongOverdue.makeExpired
        expired.postExpiryGracePeriodEndsAt.value shouldBe now.plus(postExpiryGracePeriod)
        expired.postExpiryGracePeriodEndsAt.value should be > now

  "makeExpired expires a failed fixable application, keeping its submission and outcome" in:
    agentApplicationsFailedFixable.foreach: failedFixable =>
      withClue(s"businessType=${failedFixable.businessType}: "):
        val lapsed: AgentApplication = failedFixable.makeCorrectiveActionLapsed
        val expired: AgentApplication = lapsed.makeExpired
        expired.expiredAt.value shouldBe now
        expired.postExpiryGracePeriodEndsAt.value shouldBe now.plus(postExpiryGracePeriod)
        expired.submittedAt shouldBe lapsed.submittedAt
        expired.riskingOutcomeApplication shouldBe lapsed.riskingOutcomeApplication
        expired.applicationState shouldBe Expired

  "makeExpired refuses an application that is not overdue" in:
    agentApplicationsHavingExpiryDate.foreach: havingExpiryDate =>
      withClue(s"businessType=${havingExpiryDate.businessType} state=${havingExpiryDate.applicationState}: "):
        refusalMessage(havingExpiryDate.makeExpired) should include("only an overdue application can be expired")

  "makeExpired works only for overdue applications" in:
    val refusal: String = "only an overdue application can be expired"

    ApplicationState.values.foreach: state =>
      withClue(s"state=$state: "):
        state match
          case Started => tdAll.agentApplicationLlp.afterStarted.makeOverdue.makeExpired.applicationState shouldBe Expired
          case GrsDataReceived => tdAll.agentApplicationLlp.afterGrsDataReceived.makeOverdue.makeExpired.applicationState shouldBe Expired
          case SentForRisking => refusalMessage(tdAll.agentApplicationLlp.afterDeclarationSubmitted.makeExpired) should include(refusal)
          case SentToMinerva => refusalMessage(tdAll.agentApplicationLlp.afterSentToMinerva.makeExpired) should include(refusal)
          case RiskingCompleted =>
            tdAll.agentApplicationLlp.afterRiskingCompletedFixable.makeCorrectiveActionLapsed.makeExpired.applicationState shouldBe Expired
          case Expired => refusalMessage(tdAll.agentApplicationLlp.afterStarted.makeOverdue.makeExpired.makeExpired) should include(refusal)

  "makeExpiredEmailSent is expired with the expired email sent now" in:
    agentApplicationsHavingExpiryDate.foreach: havingExpiryDate =>
      withClue(s"businessType=${havingExpiryDate.businessType} state=${havingExpiryDate.applicationState}: "):
        val expiredEmailSent: AgentApplication = havingExpiryDate.makeOverdue.makeExpiredEmailSent
        val deadline: Instant = expiredEmailSent.createdAt.plus(daysToSubmitApplication)
        expiredEmailSent.applicationState shouldBe ApplicationState.Expired
        expiredEmailSent.applicationExpiresAt shouldBe None
        expiredEmailSent.expiredAt.value shouldBe now
        expiredEmailSent.postExpiryGracePeriodEndsAt.value shouldBe now.plus(postExpiryGracePeriod)
        expiredEmailSent.expiryReminderEmailSentAt.value shouldBe deadline.minus(expiryReminderPeriod)
        expiredEmailSent.expiredEmailSentAt.value shouldBe now

  "makeExpiredEmailSent refuses an application that is not overdue" in:
    agentApplicationsHavingExpiryDate.foreach: havingExpiryDate =>
      withClue(s"businessType=${havingExpiryDate.businessType} state=${havingExpiryDate.applicationState}: "):
        refusalMessage(havingExpiryDate.makeExpiredEmailSent) should include("only an overdue application can be expired")

  "makeExpiredEmailSent works only for overdue applications" in:
    val refusal: String = "only an overdue application can be expired"

    ApplicationState.values.foreach: state =>
      withClue(s"state=$state: "):
        state match
          case Started => tdAll.agentApplicationLlp.afterStarted.makeOverdue.makeExpiredEmailSent.applicationState shouldBe Expired
          case GrsDataReceived => tdAll.agentApplicationLlp.afterGrsDataReceived.makeOverdue.makeExpiredEmailSent.applicationState shouldBe Expired
          case SentForRisking => refusalMessage(tdAll.agentApplicationLlp.afterDeclarationSubmitted.makeExpiredEmailSent) should include(refusal)
          case SentToMinerva => refusalMessage(tdAll.agentApplicationLlp.afterSentToMinerva.makeExpiredEmailSent) should include(refusal)
          case RiskingCompleted =>
            tdAll.agentApplicationLlp.afterRiskingCompletedFixable.makeCorrectiveActionLapsed.makeExpiredEmailSent.applicationState shouldBe Expired
          case Expired => refusalMessage(tdAll.agentApplicationLlp.afterStarted.makeOverdue.makeExpired.makeExpiredEmailSent) should include(refusal)

  "makeDueForDeletion puts the end of the grace period in the past, by moving the sweep rather than the end" in:
    agentApplicationsHavingExpiryDate.foreach: havingExpiryDate =>
      withClue(s"businessType=${havingExpiryDate.businessType} state=${havingExpiryDate.applicationState}: "):
        val dueForDeletion: AgentApplication = havingExpiryDate.makeOverdue.makeExpired.makeDueForDeletion
        dueForDeletion.postExpiryGracePeriodEndsAt.value should be < now
        dueForDeletion.expiredAt.value shouldBe dueForDeletion.postExpiryGracePeriodEndsAt.value.minus(postExpiryGracePeriod)
        dueForDeletion.applicationState shouldBe ApplicationState.Expired

  "makeDueForDeletion leaves the application a full submission window older than its sweep" in:
    agentApplicationsHavingExpiryDate.foreach: havingExpiryDate =>
      withClue(s"businessType=${havingExpiryDate.businessType} state=${havingExpiryDate.applicationState}: "):
        val dueForDeletion: AgentApplication = havingExpiryDate.makeOverdue.makeExpired.makeDueForDeletion
        dueForDeletion.createdAt shouldBe dueForDeletion.expiredAt.value.minus(daysToSubmitApplication)

  "makeDueForDeletion sets earlier dates on a failed fixable application" in:
    agentApplicationsFailedFixable.foreach: failedFixable =>
      withClue(s"businessType=${failedFixable.businessType}: "):
        val dueForDeletion: AgentApplication = failedFixable.makeCorrectiveActionLapsed.makeExpired.makeDueForDeletion
        dueForDeletion.postExpiryGracePeriodEndsAt.value should be < now
        dueForDeletion.expiredAt.value shouldBe dueForDeletion.postExpiryGracePeriodEndsAt.value.minus(postExpiryGracePeriod)
        correctiveActionExpiryDate(dueForDeletion) shouldBe tdAll.nowAsLocalDate.minusDays(46)
        actualDecisionDate(dueForDeletion) shouldBe tdAll.nowAsLocalDate.minusDays(91)
        dueForDeletion.submittedAt.value should be < startOfDay(actualDecisionDate(dueForDeletion))
        dueForDeletion.createdAt should be < dueForDeletion.submittedAt.value
        dueForDeletion.applicationState shouldBe Expired

  "makeDueForDeletion moves the emails already sent back with expiredAt" in:
    agentApplicationsHavingExpiryDate.foreach: havingExpiryDate =>
      withClue(s"businessType=${havingExpiryDate.businessType} state=${havingExpiryDate.applicationState}: "):
        val dueForDeletion: AgentApplication = havingExpiryDate.makeOverdue.makeExpiredEmailSent.makeDueForDeletion
        val expiredAt: Instant = dueForDeletion.expiredAt.value
        val deadline: Instant = dueForDeletion.createdAt.plus(daysToSubmitApplication)
        dueForDeletion.expiryReminderEmailSentAt.value shouldBe deadline.minus(expiryReminderPeriod)
        dueForDeletion.expiredEmailSentAt.value shouldBe expiredAt
        dueForDeletion.deletionEmailSentAt shouldBe None
        dueForDeletion.applicationState shouldBe ApplicationState.Expired

  "makeDueForDeletion works only for Expired applications, and refuses even an overdue one that has not expired" in:
    val refusal: String = "only an expired application can be due for deletion"

    ApplicationState.values.foreach: state =>
      withClue(s"state=$state: "):
        state match
          case Started => refusalMessage(tdAll.agentApplicationLlp.afterStarted.makeOverdue.makeDueForDeletion) should include(refusal)
          case GrsDataReceived => refusalMessage(tdAll.agentApplicationLlp.afterGrsDataReceived.makeOverdue.makeDueForDeletion) should include(refusal)
          case SentForRisking => refusalMessage(tdAll.agentApplicationLlp.afterDeclarationSubmitted.makeDueForDeletion) should include(refusal)
          case SentToMinerva => refusalMessage(tdAll.agentApplicationLlp.afterSentToMinerva.makeDueForDeletion) should include(refusal)
          case RiskingCompleted => refusalMessage(tdAll.agentApplicationLlp.afterRiskingCompletedApproved.makeDueForDeletion) should include(refusal)
          case Expired => tdAll.agentApplicationLlp.afterStarted.makeOverdue.makeExpired.makeDueForDeletion.applicationState shouldBe Expired

  "makeDeletionEmailSent is due for deletion with the deletion email sent now" in:
    agentApplicationsHavingExpiryDate.foreach: havingExpiryDate =>
      withClue(s"businessType=${havingExpiryDate.businessType} state=${havingExpiryDate.applicationState}: "):
        val deletionEmailSent: AgentApplication = havingExpiryDate.makeOverdue.makeExpiredEmailSent.makeDeletionEmailSent
        val expiredAt: Instant = deletionEmailSent.expiredAt.value
        val deadline: Instant = deletionEmailSent.createdAt.plus(daysToSubmitApplication)
        deletionEmailSent.postExpiryGracePeriodEndsAt.value should be < now
        deletionEmailSent.postExpiryGracePeriodEndsAt.value shouldBe expiredAt.plus(postExpiryGracePeriod)
        deletionEmailSent.createdAt shouldBe expiredAt.minus(daysToSubmitApplication)
        deletionEmailSent.expiryReminderEmailSentAt.value shouldBe deadline.minus(expiryReminderPeriod)
        deletionEmailSent.expiredEmailSentAt.value shouldBe expiredAt
        deletionEmailSent.deletionEmailSentAt.value shouldBe now
        deletionEmailSent.applicationState shouldBe ApplicationState.Expired

  "makeDeletionEmailSent works only for Expired applications, and refuses even an overdue one that has not expired" in:
    val refusal: String = "only an expired application can be due for deletion"

    ApplicationState.values.foreach: state =>
      withClue(s"state=$state: "):
        state match
          case Started => refusalMessage(tdAll.agentApplicationLlp.afterStarted.makeOverdue.makeDeletionEmailSent) should include(refusal)
          case GrsDataReceived => refusalMessage(tdAll.agentApplicationLlp.afterGrsDataReceived.makeOverdue.makeDeletionEmailSent) should include(refusal)
          case SentForRisking => refusalMessage(tdAll.agentApplicationLlp.afterDeclarationSubmitted.makeDeletionEmailSent) should include(refusal)
          case SentToMinerva => refusalMessage(tdAll.agentApplicationLlp.afterSentToMinerva.makeDeletionEmailSent) should include(refusal)
          case RiskingCompleted => refusalMessage(tdAll.agentApplicationLlp.afterRiskingCompletedApproved.makeDeletionEmailSent) should include(refusal)
          case Expired => tdAll.agentApplicationLlp.afterStarted.makeOverdue.makeExpired.makeDeletionEmailSent.applicationState shouldBe Expired

  "the failed fixable applications are one of every business type" in:
    agentApplicationsFailedFixable.map(_.businessType).toSet shouldBe BusinessType.values.toSet

  "makeCorrectiveActionExpiringIn sets the expiry date the given time ahead" in:
    agentApplicationsFailedFixable.foreach: failedFixable =>
      withClue(s"businessType=${failedFixable.businessType}: "):
        val expiringIn10Days: AgentApplication = failedFixable.makeCorrectiveActionExpiringIn(Duration.ofDays(10))
        correctiveActionExpiryDate(expiringIn10Days) shouldBe tdAll.nowAsLocalDate.plusDays(10)
        actualDecisionDate(expiringIn10Days) shouldBe tdAll.nowAsLocalDate.minusDays(35)
        expiringIn10Days.submittedAt.value should be < startOfDay(actualDecisionDate(expiringIn10Days))
        expiringIn10Days.createdAt should be < expiringIn10Days.submittedAt.value
        expiringIn10Days.applicationState shouldBe RiskingCompleted

  "makeCorrectiveActionExpiringIn accepts no time left, the last day to act" in:
    correctiveActionExpiryDate(
      tdAll.agentApplicationLlp.afterRiskingCompletedFixable.makeCorrectiveActionExpiringIn(Duration.ZERO)
    ) shouldBe tdAll.nowAsLocalDate

  "makeCorrectiveActionExpiringIn refuses a negative time left" in:
    refusalMessage(tdAll.agentApplicationLlp.afterRiskingCompletedFixable.makeCorrectiveActionExpiringIn(Duration.ofDays(-1))) should include(
      "cannot be negative"
    )

  "makeCorrectiveActionLapsed sets the expiry date to yesterday" in:
    (agentApplicationsFailedFixable :+ tdAll.agentApplicationLlp.afterRiskingCompletedNonFixable).foreach: failed =>
      withClue(s"businessType=${failed.businessType} riskingOutcome=${failed.riskingOutcomeApplication}: "):
        val lapsed: AgentApplication = failed.makeCorrectiveActionLapsed
        correctiveActionExpiryDate(lapsed) shouldBe tdAll.nowAsLocalDate.minusDays(1)
        actualDecisionDate(lapsed) shouldBe tdAll.nowAsLocalDate.minusDays(46)
        lapsed.submittedAt.value should be < startOfDay(actualDecisionDate(lapsed))
        lapsed.createdAt should be < lapsed.submittedAt.value
        lapsed.applicationState shouldBe RiskingCompleted

  "makeCorrectiveActionLapsed refuses an application that has not failed" in:
    Seq(tdAll.agentApplicationLlp.afterDeclarationSubmitted, tdAll.agentApplicationLlp.afterRiskingCompletedApproved).foreach: notFailed =>
      withClue(s"state=${notFailed.applicationState}: "):
        refusalMessage(notFailed.makeCorrectiveActionLapsed) should include("only a failed application")

  "gives back the type it was given, so a transformed Llp is still an Llp" in:
    // the ascriptions are the test: were the type widened to AgentApplication, this would not compile
    val overdue: AgentApplicationLlp = tdAll.agentApplicationLlp.afterStarted.makeOverdue
    val expired: AgentApplicationLlp = overdue.makeExpired
    val dueForDeletion: AgentApplicationLlp = expired.makeDueForDeletion
    val soleTrader: AgentApplicationSoleTrader = tdAll.agentApplicationSoleTrader.afterStarted.makeLongOverdue
    val expiryReminderEmailSent: AgentApplicationLlp = tdAll.agentApplicationLlp.afterStarted.makeExpiryReminderEmailSent
    val expiredEmailSent: AgentApplicationLlp = overdue.makeExpiredEmailSent
    val deletionEmailSent: AgentApplicationLlp = expired.makeDeletionEmailSent
    Seq[AgentApplication](
      overdue,
      expired,
      dueForDeletion,
      soleTrader,
      expiryReminderEmailSent,
      expiredEmailSent,
      deletionEmailSent
    ).map(_.applicationState) shouldBe Seq(
      ApplicationState.Started,
      ApplicationState.Expired,
      ApplicationState.Expired,
      ApplicationState.Started,
      ApplicationState.Started,
      ApplicationState.Expired,
      ApplicationState.Expired
    )

  private lazy val tdAll: TdAll = TdAll.tdAll

  private lazy val agentApplicationsHavingExpiryDate: Seq[AgentApplication] = Seq(
    tdAll.agentApplicationSoleTrader.afterStarted,
    tdAll.agentApplicationSoleTrader.afterGrsDataReceived,
    tdAll.agentApplicationLimitedCompany.afterStarted,
    tdAll.agentApplicationLimitedCompany.afterGrsDataReceived,
    tdAll.agentApplicationGeneralPartnership.afterStarted,
    tdAll.agentApplicationGeneralPartnership.afterGrsDataReceived,
    tdAll.agentApplicationLlp.afterStarted,
    tdAll.agentApplicationLlp.afterGrsDataReceived,
    tdAll.agentApplicationLimitedPartnership.afterStarted,
    tdAll.agentApplicationLimitedPartnership.afterGrsDataReceived,
    tdAll.agentApplicationScottishLimitedPartnership.afterStarted,
    tdAll.agentApplicationScottishLimitedPartnership.afterGrsDataReceived,
    tdAll.agentApplicationScottishPartnership.afterStarted,
    tdAll.agentApplicationScottishPartnership.afterGrsDataReceived
  )

  private lazy val agentApplicationsFailedFixable: Seq[AgentApplication] = Seq(
    tdAll.agentApplicationSoleTrader.afterRiskingCompletedFixable,
    tdAll.agentApplicationLimitedCompany.afterRiskingCompletedFixable,
    tdAll.agentApplicationGeneralPartnership.afterRiskingCompletedFixable,
    tdAll.agentApplicationLlp.afterRiskingCompletedFixable,
    tdAll.agentApplicationLimitedPartnership.afterRiskingCompletedFixable,
    tdAll.agentApplicationScottishLimitedPartnership.afterRiskingCompletedFixable,
    tdAll.agentApplicationScottishPartnership.afterRiskingCompletedFixable
  )

  private def correctiveActionExpiryDate(agentApplication: AgentApplication): LocalDate =
    agentApplication.riskingOutcomeApplication.value match
      case failedFixable: RiskingOutcomeApplication.FailedFixable => failedFixable.correctiveActionExpiryDate
      case failedNonFixable: RiskingOutcomeApplication.FailedNonFixable => failedNonFixable.correctiveActionExpiryDate
      case approved: RiskingOutcomeApplication.Approved => fail(s"an approved application has no corrective action expiry date: $approved")

  private def actualDecisionDate(agentApplication: AgentApplication): LocalDate = agentApplication.riskingOutcomeApplication.value.actualDecisionDate

  private def startOfDay(localDate: LocalDate): Instant = localDate.atStartOfDay(tdAll.zoneId).toInstant

  private def now: Instant = tdAll.now

  private def daysToSubmitApplication: Duration = tdAll.daysToSubmitApplication

  private def postExpiryGracePeriod: Duration = tdAll.postExpiryGracePeriod

  private def expiryReminderPeriod: Duration = tdAll.expiryReminderPeriod

  private def refusalMessage(transformed: => AgentApplication): String = intercept[IllegalArgumentException](transformed).getMessage
