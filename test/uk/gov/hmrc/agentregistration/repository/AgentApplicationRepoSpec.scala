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

  expireUnsubmittedApplicationsTestCases.foreach: testCase =>
    s"expireUnsubmittedApplications ${testCase.description}" in:
      repo.upsert(testCase.agentApplication).futureValue

      repo.expireUnsubmittedApplications().futureValue.size shouldBe testCase.expectedModifiedCount

      repo.findById(testCase.agentApplication.agentApplicationId).futureValue.value shouldBe testCase.expectedAgentApplicationAfterRun

  "expireUnsubmittedApplications test cases contain all business types" in:
    expireUnsubmittedApplicationsTestCases.map(_.agentApplication.businessType).toSet shouldBe BusinessType.values.toSet

  "expireUnsubmittedApplications returns a list of application references of applications it expired" in:
    repo.upsert(tdAll.agentApplicationLlp.afterStarted.makeOverdue).futureValue

    repo.expireUnsubmittedApplications().futureValue shouldBe Seq(tdAll.agentApplicationLlp.afterStarted.makeOverdue.applicationReference)
    repo.expireUnsubmittedApplications().futureValue shouldBe Seq.empty withClue
      "a second run has nothing left to expire"

  findExpiredDueForDeletionTestCases.foreach: testCase =>
    s"findExpiredDueForDeletion ${testCase.description}" in:
      repo.upsert(testCase.agentApplication).futureValue

      repo.findExpiredDueForDeletion().futureValue.contains(testCase.agentApplication) shouldBe testCase.expectedFound

  "findExpiredDueForDeletion test cases contain all business types" in:
    findExpiredDueForDeletionTestCases.map(_.agentApplication.businessType).toSet shouldBe BusinessType.values.toSet

  private lazy val expireUnsubmittedApplicationsTestCases: Seq[UpdateTestCase] = Seq(
    UpdateTestCase(
      description = "expires a Started application whose expiry date has passed",
      agentApplication = tdAll.agentApplicationLimitedCompany.afterStarted.makeOverdue,
      expectedModifiedCount = 1L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationLimitedCompany.afterStarted.makeOverdue.makeExpired
    ),
    UpdateTestCase(
      description = "expires a GrsDataReceived application whose expiry date has passed",
      agentApplication = tdAll.agentApplicationGeneralPartnership.afterGrsDataReceived.makeOverdue.copy(applicationReference =
        ApplicationReference("unique-2")
      ),
      expectedModifiedCount = 1L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationGeneralPartnership.afterGrsDataReceived.makeOverdue.makeExpired.copy(applicationReference =
        ApplicationReference("unique-2")
      )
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
      description = "expires an application due yesterday",
      agentApplication = tdAll.agentApplicationLimitedPartnership.afterStarted.makeOverdueBy(Duration.ofDays(1)),
      expectedModifiedCount = 1L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationLimitedPartnership.afterStarted.makeOverdueBy(Duration.ofDays(1)).makeExpired
    ),
    UpdateTestCase(
      description = "does not expire an application due earlier today",
      agentApplication = tdAll.agentApplicationLlp.afterStarted.makeOverdueBy(Duration.ofHours(1)),
      expectedModifiedCount = 0L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationLlp.afterStarted.makeOverdueBy(Duration.ofHours(1))
    ),
    UpdateTestCase(
      description = "does not expire an application due later today",
      agentApplication = tdAll.agentApplicationGeneralPartnership.afterStarted.makeExpiringIn(Duration.ofHours(1)),
      expectedModifiedCount = 0L,
      expectedAgentApplicationAfterRun = tdAll.agentApplicationGeneralPartnership.afterStarted.makeExpiringIn(Duration.ofHours(1))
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
    ),
    FindTestCase(
      description = "finds an Expired application whose grace period ends later today",
      agentApplication = tdAll.agentApplicationSoleTrader.afterStarted.makeOverdue.makeExpired.makeGracePeriodEndingIn(Duration.ofHours(1)),
      expectedFound = true
    ),
    FindTestCase(
      description = "does not find an Expired application whose grace period ends tomorrow",
      agentApplication = tdAll.agentApplicationLimitedCompany.afterStarted.makeOverdue.makeExpired.makeGracePeriodEndingIn(Duration.ofDays(1)),
      expectedFound = false
    ),
    FindTestCase(
      description = "finds a failed non-fixable application due today",
      agentApplication = tdAll.agentApplicationGeneralPartnership.afterRiskingCompletedNonFixable.makeCorrectiveActionExpiringIn(Duration.ZERO),
      expectedFound = true
    ),
    FindTestCase(
      description = "does not find a failed non-fixable application due tomorrow",
      agentApplication = tdAll.agentApplicationLlp.afterRiskingCompletedNonFixable.makeCorrectiveActionExpiringIn(Duration.ofDays(1)),
      expectedFound = false
    )
  )
