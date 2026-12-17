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

import play.api.mvc.RequestHeader
import uk.gov.hmrc.agentregistration.services.FailedFixableExpiryService
import uk.gov.hmrc.agentregistration.services.UnsubmittedExpiryService
import uk.gov.hmrc.agentregistration.services.email.EmailServiceForFailedFixableExpired
import uk.gov.hmrc.agentregistration.services.email.EmailServiceForFailedFixableReminder
import uk.gov.hmrc.agentregistration.services.email.EmailServiceForUnsubmittedExpired
import uk.gov.hmrc.agentregistration.services.email.EmailServiceForUnsubmittedReminder
import uk.gov.hmrc.agentregistration.util.EmptyRequest
import uk.gov.hmrc.agentregistration.shared.util.ProcessInSequence
import uk.gov.hmrc.agentregistration.util.RequestAwareLogging

import javax.inject.Inject
import javax.inject.Singleton
import scala.concurrent.ExecutionContext
import scala.concurrent.Future

@Singleton
class ApplicationExpiryRunner @Inject() (
  unsubmittedExpiryService: UnsubmittedExpiryService,
  failedFixableExpiryService: FailedFixableExpiryService,
  emailServiceForUnsubmittedReminder: EmailServiceForUnsubmittedReminder,
  emailServiceForFailedFixableReminder: EmailServiceForFailedFixableReminder,
  emailServiceForUnsubmittedExpired: EmailServiceForUnsubmittedExpired,
  emailServiceForFailedFixableExpired: EmailServiceForFailedFixableExpired
)(using ec: ExecutionContext)
extends RequestAwareLogging:

  val stages: Seq[Stage] = Seq(
    Stage(name = "UnsubmittedExpiryService.processExpiry", run = unsubmittedExpiryService.processExpiry()),
    Stage(name = "FailedFixableExpiryService.processExpiry", run = failedFixableExpiryService.processExpiry()),
    Stage(name = "EmailServiceForUnsubmittedReminder.processEmails", run = emailServiceForUnsubmittedReminder.processEmails()),
    Stage(name = "EmailServiceForFailedFixableReminder.processEmails", run = emailServiceForFailedFixableReminder.processEmails()),
    Stage(name = "EmailServiceForUnsubmittedExpired.processEmails", run = emailServiceForUnsubmittedExpired.processEmails()),
    Stage(name = "EmailServiceForFailedFixableExpired.processEmails", run = emailServiceForFailedFixableExpired.processEmails())
  )

  def run(): Future[Unit] =
    given RequestHeader = EmptyRequest.emptyRequestHeader
    logger.info("ApplicationExpiryRunner: Started...")
    ProcessInSequence
      .processAllInSequence(stages)(stage => runStage(stage)):
        case (throwable, stage) => logger.error(s"ApplicationExpiryRunner: Stage failed: ${stage.name}, continuing with remaining stages", throwable)
      .map(_ => logger.info("ApplicationExpiryRunner: DONE"))

  private def runStage(stage: Stage)(using RequestHeader): Future[Unit] =
    logger.info(s"ApplicationExpiryRunner: Stage started: ${stage.name}")
    stage.run.map(_ => logger.info(s"ApplicationExpiryRunner: Stage completed: ${stage.name}"))
