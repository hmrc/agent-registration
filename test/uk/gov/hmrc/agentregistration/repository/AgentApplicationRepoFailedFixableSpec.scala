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

import uk.gov.hmrc.agentregistration.shared.AgentApplication
import uk.gov.hmrc.agentregistration.shared.BusinessType
import uk.gov.hmrc.agentregistration.shared.testdata.agentapplication.ExpiryTransformations.*
import uk.gov.hmrc.agentregistration.testsupport.ISpec

import java.time.Duration

class AgentApplicationRepoFailedFixableSpec
extends ISpec:

  private lazy val repo: AgentApplicationRepo = app.injector.instanceOf[AgentApplicationRepo]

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

  expireFailedFixableApplicationsTestCases.foreach: testCase =>
    s"expireFailedFixableApplications ${testCase.description}" in:
      repo.upsert(testCase.agentApplication).futureValue

      repo.expireFailedFixableApplications().futureValue.size shouldBe testCase.expectedModifiedCount

      repo.findById(testCase.agentApplication.agentApplicationId).futureValue.value shouldBe testCase.expectedAgentApplicationAfterRun

  "expireFailedFixableApplications test cases contain all business types" in:
    expireFailedFixableApplicationsTestCases.map(_.agentApplication.businessType).toSet shouldBe BusinessType.values.toSet

  findFailedFixableForExpiryReminderEmailTestCases.foreach: testCase =>
    s"findFailedFixableForExpiryReminderEmail ${testCase.description}" in:
      repo.upsert(testCase.agentApplication).futureValue

      repo.findFailedFixableForExpiryReminderEmail().futureValue.contains(testCase.agentApplication) shouldBe testCase.expectedFound

  "findFailedFixableForExpiryReminderEmail test cases contain all business types" in:
    findFailedFixableForExpiryReminderEmailTestCases.map(_.agentApplication.businessType).toSet shouldBe BusinessType.values.toSet

  findFailedFixableForExpiredEmailTestCases.foreach: testCase =>
    s"findFailedFixableForExpiredEmail ${testCase.description}" in:
      repo.upsert(testCase.agentApplication).futureValue

      repo.findFailedFixableForExpiredEmail().futureValue.contains(testCase.agentApplication) shouldBe testCase.expectedFound

  "findFailedFixableForExpiredEmail test cases contain all business types" in:
    findFailedFixableForExpiredEmailTestCases.map(_.agentApplication.businessType).toSet shouldBe BusinessType.values.toSet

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

  private lazy val findFailedFixableForExpiryReminderEmailTestCases: Seq[FindTestCase] = Seq(
    FindTestCase(
      description = "finds an application due in 10 days",
      agentApplication = tdAll.agentApplicationLlp.afterRiskingCompletedFixable.makeCorrectiveActionExpiringIn(Duration.ofDays(10)),
      expectedFound = true
    ),
    FindTestCase(
      description = "does not find an application due in 11 days",
      agentApplication = tdAll.agentApplicationLimitedPartnership.afterRiskingCompletedFixable.makeCorrectiveActionExpiringIn(Duration.ofDays(11)),
      expectedFound = false
    ),
    FindTestCase(
      description = "finds an application due in 3 days",
      agentApplication = tdAll.agentApplicationScottishLimitedPartnership.afterRiskingCompletedFixable.makeCorrectiveActionExpiringIn(Duration.ofDays(3)),
      expectedFound = true
    ),
    FindTestCase(
      description = "finds an application due today",
      agentApplication = tdAll.agentApplicationScottishPartnership.afterRiskingCompletedFixable.makeCorrectiveActionExpiringIn(Duration.ZERO),
      expectedFound = true
    ),
    FindTestCase(
      description = "does not find an application due yesterday",
      agentApplication = tdAll.agentApplicationSoleTrader.afterRiskingCompletedFixable.makeCorrectiveActionLapsed,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find an application already sent the reminder",
      agentApplication = tdAll.agentApplicationLimitedCompany.afterRiskingCompletedFixable.makeCorrectiveActionReminderEmailSent,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a failed non-fixable application",
      agentApplication = tdAll.agentApplicationGeneralPartnership.afterRiskingCompletedNonFixable.makeCorrectiveActionExpiringIn(Duration.ofDays(3)),
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a Started application",
      agentApplication = tdAll.agentApplicationLlp.afterStarted.makeDueForExpiry,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a GrsDataReceived application",
      agentApplication = tdAll.agentApplicationLimitedPartnership.afterContactDetailsComplete.makeDueForExpiry,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a resubmitted SentForRisking application",
      agentApplication = tdAll.agentApplicationScottishLimitedPartnership.afterResubmitted.makeCorrectiveActionExpiringIn(Duration.ofDays(3)),
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a resubmitted SentToMinerva application",
      agentApplication = tdAll.agentApplicationScottishPartnership.afterResubmittedSentToMinerva.makeCorrectiveActionExpiringIn(Duration.ofDays(3)),
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find an Expired application",
      agentApplication = tdAll.agentApplicationSoleTrader.afterRiskingCompletedFixable.makeCorrectiveActionLapsed.makeExpired,
      expectedFound = false
    )
  )

  private lazy val findFailedFixableForExpiredEmailTestCases: Seq[FindTestCase] = Seq(
    FindTestCase(
      description = "does not find a Started application",
      agentApplication = tdAll.agentApplicationLimitedCompany.afterStarted,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a GrsDataReceived application",
      agentApplication = tdAll.agentApplicationGeneralPartnership.afterGrsDataReceived,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a resubmitted SentForRisking application",
      agentApplication = tdAll.agentApplicationLlp.afterResubmitted,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a resubmitted SentToMinerva application",
      agentApplication = tdAll.agentApplicationLimitedPartnership.afterResubmittedSentToMinerva,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find a RiskingCompleted application",
      agentApplication = tdAll.agentApplicationScottishLimitedPartnership.afterRiskingCompletedFixable.makeCorrectiveActionLapsed,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find an Expired unsubmitted application",
      agentApplication = tdAll.agentApplicationScottishPartnership.afterContactDetailsComplete.makeOverdue.makeExpired,
      expectedFound = false
    ),
    FindTestCase(
      description = "finds an Expired application in its grace period",
      agentApplication = tdAll.agentApplicationSoleTrader.afterRiskingCompletedFixable.makeCorrectiveActionLapsed.makeExpired,
      expectedFound = true
    ),
    FindTestCase(
      description = "does not find an application past its grace period",
      agentApplication = tdAll.agentApplicationLimitedCompany.afterRiskingCompletedFixable.makeCorrectiveActionLapsed.makeExpired.makeDueForDeletion,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find an application already sent the email",
      agentApplication = tdAll.agentApplicationGeneralPartnership.afterRiskingCompletedFixable.makeCorrectiveActionLapsed.makeExpiredEmailSent,
      expectedFound = false
    ),
    FindTestCase(
      description = "does not find an application whose grace period ends today",
      agentApplication = tdAll
        .agentApplicationLlp
        .afterRiskingCompletedFixable
        .makeCorrectiveActionLapsed
        .makeExpired
        .makeGracePeriodEndingIn(Duration.ofHours(1)),
      expectedFound = false
    ),
    FindTestCase(
      description = "finds an application whose grace period ends tomorrow",
      agentApplication = tdAll
        .agentApplicationLimitedPartnership
        .afterRiskingCompletedFixable
        .makeCorrectiveActionLapsed
        .makeExpired
        .makeGracePeriodEndingIn(Duration.ofDays(1)),
      expectedFound = true
    )
  )
