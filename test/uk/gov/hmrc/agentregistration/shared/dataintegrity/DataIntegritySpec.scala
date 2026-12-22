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

package uk.gov.hmrc.agentregistration.shared.dataintegrity

import java.time.Duration
import uk.gov.hmrc.agentregistration.shared.AgentApplication
import uk.gov.hmrc.agentregistration.shared.AgentApplicationId
import uk.gov.hmrc.agentregistration.shared.AgentApplicationLlp
import uk.gov.hmrc.agentregistration.shared.individual.IndividualProvidedDetails
import uk.gov.hmrc.agentregistration.shared.testdata.agentapplication.ExpiryTransformations.*
import uk.gov.hmrc.agentregistration.testsupport.UnitSpec
import uk.gov.hmrc.agentregistration.testsupport.testdata.TdAll.tdAll

class DataIntegritySpec
extends UnitSpec:

  private final case class TestCase(
    description: String,
    agentApplication: AgentApplication,
    expectedViolations: Seq[String]
  )

  Seq(
    TestCase(
      description = "finds no violation for a resubmitted application",
      agentApplication = tdAll.agentApplicationLlp.afterResubmitted,
      expectedViolations = Seq.empty
    ),
    TestCase(
      description = "finds no violation for an unsubmitted application expired and due for deletion",
      agentApplication = tdAll.agentApplicationSoleTrader.afterStarted.makeOverdue.makeExpired.makeDueForDeletion,
      expectedViolations = Seq.empty
    ),
    TestCase(
      description = "finds no violation for an expired failed fixable application",
      agentApplication = tdAll.agentApplicationLimitedCompany.afterRiskingCompletedFixable.makeCorrectiveActionLapsed.makeExpired,
      expectedViolations = Seq.empty
    ),
    TestCase(
      description = "finds no violation for an expired failed fixable application with its emails sent",
      agentApplication =
        tdAll
          .agentApplicationGeneralPartnership
          .afterRiskingCompletedFixable
          .makeCorrectiveActionLapsed
          .makeExpiredEmailSent
          .makeDeletionEmailSent,
      expectedViolations = Seq.empty
    ),
    TestCase(
      description = "finds no violation for a deletion email sent on the day the grace period ends",
      agentApplication = tdAll.agentApplicationLlp.afterStarted.makeOverdue.makeExpired.makeGracePeriodEndingIn(Duration.ofHours(1)).copy(
        deletionEmailSentAt = Some(tdAll.now)
      ),
      expectedViolations = Seq.empty
    ),
    TestCase(
      description = "finds a violation for a deletion email sent the day before the grace period ends",
      agentApplication = tdAll.agentApplicationLlp.afterStarted.makeOverdue.makeExpired.makeGracePeriodEndingIn(Duration.ofDays(1)).copy(
        deletionEmailSentAt = Some(tdAll.now)
      ),
      expectedViolations = Seq("deletionEmailSentAt should not be before postExpiryGracePeriodEndsAt in Expired state")
    ),
    TestCase(
      description = "finds a violation for an application that expires before it was created",
      agentApplication = tdAll.agentApplicationLimitedPartnership.afterStarted.copy(
        applicationExpiresAt = Some(tdAll.createdAt.minus(Duration.ofDays(1)))
      ),
      expectedViolations = Seq("an application expires after it is created, but 2059-11-14T16:33:51.880Z is not after 2059-11-15T16:33:51.880Z")
    ),
    TestCase(
      description = "finds a violation for an application submitted before it was created",
      agentApplication = tdAll.agentApplicationScottishLimitedPartnership.afterDeclarationSubmitted.copy(
        submittedAt = Some(tdAll.createdAt.minusSeconds(1))
      ),
      expectedViolations = Seq("an application is submitted after it is created, but 2059-11-15T16:33:50.880Z is not after 2059-11-15T16:33:51.880Z")
    ),
    TestCase(
      description = "finds both violations for a grace period ending before the expiry",
      agentApplication = tdAll.agentApplicationScottishPartnership.afterStarted.makeOverdue.makeExpired.copy(
        postExpiryGracePeriodEndsAt = Some(tdAll.expiredAt.minusSeconds(1))
      ),
      expectedViolations = Seq(
        "expiredAt should not be after postExpiryGracePeriodEndsAt in Expired state",
        "the grace period ends after the application expired, but 2059-11-25T16:33:50.880Z is not after 2059-11-25T16:33:51.880Z"
      )
    ),
    TestCase(
      description = "finds both violations for an expired application with no expiry dates",
      agentApplication = tdAll.agentApplicationLlp.afterRiskingCompletedFixable.makeCorrectiveActionLapsed.makeExpired.copy(
        expiredAt = None,
        postExpiryGracePeriodEndsAt = None
      ),
      expectedViolations = Seq(
        "postExpiryGracePeriodEndsAt should be defined in Expired state",
        "expiredAt should be defined in Expired state"
      )
    ),
    TestCase(
      description = "finds a violation for an expired failed non-fixable application",
      agentApplication = tdAll.agentApplicationSoleTrader.afterRiskingCompletedFixable.makeCorrectiveActionLapsed.makeExpired.copy(
        riskingOutcomeApplication = Some(tdAll.riskingOutcomeApplication.failedNonFixable)
      ),
      expectedViolations = Seq("riskingOutcomeApplication should be FailedFixable in Expired state after submission")
    ),
    TestCase(
      description = "finds both violations for an application expired before its risking outcome",
      agentApplication = tdAll.agentApplicationLimitedCompany.afterRiskingCompletedFixable.makeCorrectiveActionLapsed.makeExpired.copy(
        riskingOutcomeApplication = None,
        riskingOutcomeEntity = None
      ),
      expectedViolations = Seq(
        "riskingOutcomeApplication should be FailedFixable in Expired state after submission",
        "riskingOutcomeEntity should be defined in Expired state after submission"
      )
    )
  ).foreach: testCase =>
    s"violations ${testCase.description}" in:
      DataIntegrity.violations(testCase.agentApplication) shouldBe
        testCase.expectedViolations.map(violation => s"integrity check failed [applicationReference=APPREF123]: $violation")

  "violations finds no violation for an individual created after its application" in:
    DataIntegrity.violations(individual, application) shouldBe Seq.empty

  "violations finds a violation for an individual created before its application" in:
    val createdBeforeApplication: IndividualProvidedDetails = individual.copy(createdAt = application.createdAt.minusSeconds(1))
    DataIntegrity.violations(createdBeforeApplication, application).mkString should include("should be after the application was created")

  "violations finds a violation for an individual that belongs to a different application" in:
    val anotherApplication: AgentApplicationLlp = application.copy(_id = AgentApplicationId("another-application"))
    DataIntegrity.violations(individual, anotherApplication).mkString should include("belongs to")

  private def application: AgentApplicationLlp = tdAll.agentApplicationLlp.afterDeclarationSubmitted

  private def individual: IndividualProvidedDetails = tdAll.providedDetails.afterFinished
