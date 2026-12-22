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

package uk.gov.hmrc.agentregistration.runner

import uk.gov.hmrc.agentregistration.connectors.email.EmailTemplateId
import uk.gov.hmrc.agentregistration.connectors.email.SendEmailRequest
import uk.gov.hmrc.agentregistration.repository.AgentApplicationRepo
import uk.gov.hmrc.agentregistration.shared.AgentApplication
import uk.gov.hmrc.agentregistration.shared.testdata.agentapplication.ExpiryTransformations.*
import uk.gov.hmrc.agentregistration.testsupport.ISpec
import uk.gov.hmrc.agentregistration.testsupport.wiremock.stubs.EmailStubs

import java.time.Duration

class ApplicationExpiryRunnerSpec
extends ISpec:

  private lazy val applicationExpiryRunner: ApplicationExpiryRunner = app.injector.instanceOf[ApplicationExpiryRunner]
  private lazy val agentApplicationRepo: AgentApplicationRepo = app.injector.instanceOf[AgentApplicationRepo]

  private def expectedExpiryReminderEmail(agentApplication: AgentApplication): SendEmailRequest = SendEmailRequest(
    to = Seq(tdAll.applicantEmailAddress),
    templateId = EmailTemplateId.ApplicationExpiryReminder,
    parameters = Map(
      "agentName" -> tdAll.applicantName.value,
      "applicationRef" -> agentApplication.applicationReference.value,
      "expiryDate" -> "5 December 2059",
      "deletionDate" -> "20 January 2060"
    )
  )

  private def expectedExpiredEmail(agentApplication: AgentApplication): SendEmailRequest = SendEmailRequest(
    to = Seq(tdAll.applicantEmailAddress),
    templateId = EmailTemplateId.ApplicationExpired,
    parameters = Map(
      "agentName" -> tdAll.applicantName.value,
      "applicationRef" -> agentApplication.applicationReference.value,
      "deletionDate" -> "9 January 2060"
    )
  )

  private def expectedFailedFixableReminderEmail(agentApplication: AgentApplication): SendEmailRequest = SendEmailRequest(
    to = Seq(tdAll.applicantEmailAddress),
    templateId = EmailTemplateId.ApplicationFixableFailureExpiryReminder,
    parameters = Map(
      "agentName" -> tdAll.applicantName.value,
      "applicationRef" -> agentApplication.applicationReference.value,
      "expiryDate" -> "5 December 2059"
    )
  )

  private def expectedFailedFixableExpiredEmail(agentApplication: AgentApplication): SendEmailRequest = SendEmailRequest(
    to = Seq(tdAll.applicantEmailAddress),
    templateId = EmailTemplateId.ApplicationFixableFailureExpired,
    parameters = Map(
      "agentName" -> tdAll.applicantName.value,
      "applicationRef" -> agentApplication.applicationReference.value
    )
  )

  private final case class TestCase(
    description: String,
    agentApplication: AgentApplication,
    emailSendSuccessfully: Boolean,
    expectedEmail: SendEmailRequest,
    expectedAgentApplicationAfterRun: AgentApplication
  )

  "stages lists the two expiries, then the reminder emails, then the expired emails" in:
    applicationExpiryRunner.stages.map(_.name) shouldBe Seq(
      "UnsubmittedExpiryService.processExpiry",
      "FailedFixableExpiryService.processExpiry",
      "EmailServiceForUnsubmittedReminder.processEmails",
      "EmailServiceForFailedFixableReminder.processEmails",
      "EmailServiceForUnsubmittedExpired.processEmails",
      "EmailServiceForFailedFixableExpired.processEmails"
    )

  Seq(
    TestCase(
      description = "sends the reminder to an application with 10 days left and does not expire it",
      agentApplication = tdAll.agentApplicationLlp.afterContactDetailsComplete.makeDueForExpiry,
      emailSendSuccessfully = true,
      expectedEmail = expectedExpiryReminderEmail(tdAll.agentApplicationLlp.afterContactDetailsComplete),
      expectedAgentApplicationAfterRun = tdAll.agentApplicationLlp.afterContactDetailsComplete.makeExpiryReminderEmailSent
    ),
    TestCase(
      description = "expires an application whose expiry date has passed and sends the expired email in the same run",
      agentApplication = tdAll.agentApplicationLlp.afterContactDetailsComplete.makeOverdue,
      emailSendSuccessfully = true,
      expectedEmail = expectedExpiredEmail(tdAll.agentApplicationLlp.afterContactDetailsComplete),
      expectedAgentApplicationAfterRun = tdAll.agentApplicationLlp.afterContactDetailsComplete.makeOverdue.makeExpiredEmailSent
    ),
    TestCase(
      description = "expires a long overdue application and sends only the expired email, never a reminder",
      agentApplication = tdAll.agentApplicationLlp.afterContactDetailsComplete.makeLongOverdue,
      emailSendSuccessfully = true,
      expectedEmail = expectedExpiredEmail(tdAll.agentApplicationLlp.afterContactDetailsComplete),
      expectedAgentApplicationAfterRun = tdAll.agentApplicationLlp.afterContactDetailsComplete.makeLongOverdue.makeExpiredEmailSent
    ),
    TestCase(
      description = "sends the reminder to a failed fixable application with 10 days left",
      agentApplication = tdAll.agentApplicationLlp.afterRiskingCompletedFixable.makeCorrectiveActionExpiringIn(Duration.ofDays(10)),
      emailSendSuccessfully = true,
      expectedEmail = expectedFailedFixableReminderEmail(tdAll.agentApplicationLlp.afterRiskingCompletedFixable),
      expectedAgentApplicationAfterRun = tdAll.agentApplicationLlp.afterRiskingCompletedFixable.makeCorrectiveActionReminderEmailSent
    ),
    TestCase(
      description = "expires a failed fixable application and sends its expired email in the same run",
      agentApplication = tdAll.agentApplicationLlp.afterRiskingCompletedFixable.makeCorrectiveActionLapsed,
      emailSendSuccessfully = true,
      expectedEmail = expectedFailedFixableExpiredEmail(tdAll.agentApplicationLlp.afterRiskingCompletedFixable),
      expectedAgentApplicationAfterRun = tdAll.agentApplicationLlp.afterRiskingCompletedFixable.makeCorrectiveActionLapsed.makeExpiredEmailSent
    ),
    TestCase(
      description = "expires the application, with no expired email recorded, when the email service fails, so the next run retries",
      agentApplication = tdAll.agentApplicationLlp.afterContactDetailsComplete.makeOverdue,
      emailSendSuccessfully = false,
      expectedEmail = expectedExpiredEmail(tdAll.agentApplicationLlp.afterContactDetailsComplete),
      expectedAgentApplicationAfterRun = tdAll.agentApplicationLlp.afterContactDetailsComplete.makeOverdue.makeExpired
    )
  ).foreach: testCase =>
    s"run ${testCase.description}" in:
      if testCase.emailSendSuccessfully
      then EmailStubs.stubSendEmail(testCase.expectedEmail)
      else EmailStubs.stubSendEmailFailure(testCase.expectedEmail)
      agentApplicationRepo.upsert(testCase.agentApplication).futureValue

      applicationExpiryRunner.run().futureValue

      EmailStubs.verifySendEmail(count = 1)
      agentApplicationRepo.findById(testCase.agentApplication.agentApplicationId).futureValue.value shouldBe testCase.expectedAgentApplicationAfterRun
