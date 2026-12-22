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

import uk.gov.hmrc.agentregistration.services.email.EmailRecipient
import uk.gov.hmrc.agentregistration.shared.AgentApplication
import uk.gov.hmrc.agentregistration.shared.BusinessType
import uk.gov.hmrc.agentregistration.shared.testdata.agentapplication.ExpiryTransformations.*
import uk.gov.hmrc.agentregistration.testsupport.ISpec

import java.time.Duration

class AgentApplicationRepoEmailsSpec
extends ISpec:

  private lazy val repo: AgentApplicationRepo = app.injector.instanceOf[AgentApplicationRepo]

  private final case class FindTestCase(
    description: String,
    agentApplication: AgentApplication,
    expectedFound: Boolean
  )

  findUnsubmittedForExpiryReminderEmailTestCases.foreach: testCase =>
    s"findUnsubmittedForExpiryReminderEmail ${testCase.description}" in:
      repo.upsert(testCase.agentApplication).futureValue

      repo.findUnsubmittedForExpiryReminderEmail().futureValue.contains(testCase.agentApplication) shouldBe testCase.expectedFound

  "findUnsubmittedForExpiryReminderEmail test cases contain all business types" in:
    findUnsubmittedForExpiryReminderEmailTestCases.map(_.agentApplication.businessType).toSet shouldBe BusinessType.values.toSet

  findUnsubmittedForExpiredEmailTestCases.foreach: testCase =>
    s"findUnsubmittedForExpiredEmail ${testCase.description}" in:
      repo.upsert(testCase.agentApplication).futureValue

      repo.findUnsubmittedForExpiredEmail().futureValue.contains(testCase.agentApplication) shouldBe testCase.expectedFound

  "findUnsubmittedForExpiredEmail test cases contain all business types" in:
    findUnsubmittedForExpiredEmailTestCases.map(_.agentApplication.businessType).toSet shouldBe BusinessType.values.toSet

  findUnsubmittedForDeletionEmailTestCases.foreach: testCase =>
    s"findUnsubmittedForDeletionEmail ${testCase.description}" in:
      repo.upsert(testCase.agentApplication).futureValue

      repo.findUnsubmittedForDeletionEmail().futureValue.contains(testCase.agentApplication) shouldBe testCase.expectedFound

  "findUnsubmittedForDeletionEmail test cases contain all business types" in:
    findUnsubmittedForDeletionEmailTestCases.map(_.agentApplication.businessType).toSet shouldBe BusinessType.values.toSet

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
    s"findUnsubmittedForExpiredEmail agrees with EmailRecipient.resolve for an application with ${testCase.description}" in:
      val expired: AgentApplication = testCase.agentApplication.makeOverdue.makeExpired
      EmailRecipient.resolve(expired).isDefined shouldBe testCase.hasVerifiedEmailAddress
      repo.upsert(expired).futureValue

      repo.findUnsubmittedForExpiredEmail().futureValue.contains(expired) shouldBe testCase.hasVerifiedEmailAddress

  private lazy val findUnsubmittedForExpiryReminderEmailTestCases: Seq[FindTestCase] = Seq(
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
      description = "does not find an application due in 11 days",
      agentApplication = tdAll.agentApplicationLimitedCompany.afterContactDetailsComplete.makeExpiringIn(Duration.ofDays(11)),
      expectedFound = false
    ),
    FindTestCase(
      description = "finds an application due in 10 days",
      agentApplication = tdAll.agentApplicationGeneralPartnership.afterContactDetailsComplete.makeExpiringIn(Duration.ofDays(10)),
      expectedFound = true
    ),
    FindTestCase(
      description = "finds an application due in 10 days, late in the evening",
      agentApplication = tdAll.agentApplicationScottishPartnership.afterContactDetailsComplete.makeExpiringIn(Duration.ofDays(10).plusHours(7)),
      expectedFound = true
    ),
    FindTestCase(
      description = "finds an application due in 3 days",
      agentApplication = tdAll.agentApplicationLlp.afterContactDetailsComplete.makeExpiringIn(Duration.ofDays(3)),
      expectedFound = true
    ),
    FindTestCase(
      description = "finds an application due earlier today",
      agentApplication = tdAll.agentApplicationLimitedPartnership.afterContactDetailsComplete.makeOverdueBy(Duration.ofHours(1)),
      expectedFound = true
    ),
    FindTestCase(
      description = "does not find an application due yesterday",
      agentApplication = tdAll.agentApplicationScottishLimitedPartnership.afterContactDetailsComplete.makeOverdueBy(Duration.ofDays(1)),
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a long overdue application",
      agentApplication = tdAll.agentApplicationScottishPartnership.afterContactDetailsComplete.makeLongOverdue,
      expectedFound = false
    )
  )

  private lazy val findUnsubmittedForExpiredEmailTestCases: Seq[FindTestCase] = Seq(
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
    ),
    FindTestCase(
      description = "does not find an application whose grace period ends today",
      agentApplication = tdAll.agentApplicationSoleTrader.afterContactDetailsComplete.makeOverdue.makeExpired.makeGracePeriodEndingIn(Duration.ofHours(1)),
      expectedFound = false
    ),
    FindTestCase(
      description = "finds an application whose grace period ends tomorrow",
      agentApplication = tdAll.agentApplicationLimitedCompany.afterContactDetailsComplete.makeOverdue.makeExpired.makeGracePeriodEndingIn(Duration.ofDays(1)),
      expectedFound = true
    )
  )

  private lazy val findUnsubmittedForDeletionEmailTestCases: Seq[FindTestCase] = Seq(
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
      description = "does not find an Expired failed fixable application past its grace period",
      agentApplication = tdAll.agentApplicationGeneralPartnership.afterRiskingCompletedFixable.makeCorrectiveActionLapsed.makeExpired.makeDueForDeletion,
      expectedFound = false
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
    ),
    FindTestCase(
      description = "finds an application whose grace period ends later today",
      agentApplication = tdAll.agentApplicationSoleTrader.afterContactDetailsComplete.makeOverdue.makeExpired.makeGracePeriodEndingIn(Duration.ofHours(1)),
      expectedFound = true
    ),
    FindTestCase(
      description = "does not find an application whose grace period ends tomorrow",
      agentApplication = tdAll.agentApplicationLimitedCompany.afterContactDetailsComplete.makeOverdue.makeExpired.makeGracePeriodEndingIn(Duration.ofDays(1)),
      expectedFound = false
    )
  )
