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

package uk.gov.hmrc.agentregistration.audit

import com.google.inject.Inject
import com.google.inject.Singleton
import play.api.libs.json.OWrites
import play.api.mvc.RequestHeader
import uk.gov.hmrc.agentregistration.audit.ApplicationExpired.ExpiryReason
import uk.gov.hmrc.agentregistration.shared.ApplicationReference
import uk.gov.hmrc.agentregistration.util.RequestAwareLogging
import uk.gov.hmrc.agentregistration.util.RequestSupport
import uk.gov.hmrc.agentregistration.util.RequestSupport.hc
import uk.gov.hmrc.play.audit.DefaultAuditConnector

import scala.concurrent.ExecutionContext

@Singleton
class AuditService @Inject (
  auditConnector: DefaultAuditConnector
)(using ExecutionContext)
extends RequestAwareLogging:

  def auditApplicationExpiry(
    applicationReference: ApplicationReference,
    expiryReason: ExpiryReason
  )(using RequestHeader): Unit = sendEvent(ApplicationExpired(
    applicationReference = applicationReference,
    expiryReason = expiryReason
  ))

  def auditApplicationDeletion(
    applicationReference: ApplicationReference,
    deletionReason: ApplicationDeleted.DeletionReason,
    deletedBy: ApplicationDeleted.DeletedBy
  )(using RequestHeader): Unit = sendEvent(ApplicationDeleted(
    applicationReference = applicationReference,
    deletionReason = deletionReason,
    deletedBy = deletedBy
  ))

  private def sendEvent[E <: AuditEvent](auditEvent: E)(using
    RequestHeader,
    OWrites[E]
  ): Unit =
    logger.debug(s"send ExplicitAudit event: ${auditEvent.auditType}...")
    auditConnector.sendExplicitAudit(
      auditType = auditEvent.auditType,
      detail = auditEvent
    )
