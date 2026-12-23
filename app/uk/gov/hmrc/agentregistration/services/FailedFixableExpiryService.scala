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

package uk.gov.hmrc.agentregistration.services

import play.api.mvc.RequestHeader
import uk.gov.hmrc.agentregistration.audit.ApplicationExpired.ExpiryReason
import uk.gov.hmrc.agentregistration.audit.AuditService
import uk.gov.hmrc.agentregistration.repository.AgentApplicationRepo
import uk.gov.hmrc.agentregistration.util.RequestAwareLogging

import javax.inject.Inject
import javax.inject.Singleton
import scala.concurrent.ExecutionContext
import scala.concurrent.Future

@Singleton
class FailedFixableExpiryService @Inject() (
  agentApplicationRepo: AgentApplicationRepo,
  auditService: AuditService
)(using ExecutionContext)
extends RequestAwareLogging:

  def processExpiry()(using RequestHeader): Future[Unit] =
    logger.info("Expiring failed fixable applications: Started...")
    agentApplicationRepo
      .expireFailedFixableApplications()
      .map: applicationReferences =>
        logger.info(s"Expiring failed fixable applications: marked total of ${applicationReferences.size} as Expired DONE")
        applicationReferences.foreach: applicationReference =>
          logger.info(s"[ApplicationExpiryService.processExpiry] Scheduled expiry of failed fixable application: ${applicationReference.value} DONE")
          auditService.auditApplicationExpiry(
            applicationReference = applicationReference,
            expiryReason = ExpiryReason.FixableFailuresNotResubmitted
          )
