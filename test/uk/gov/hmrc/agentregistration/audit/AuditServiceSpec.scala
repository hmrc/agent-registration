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

import play.api.libs.json.Json
import play.api.mvc.RequestHeader
import uk.gov.hmrc.agentregistration.shared.AgentApplicationLlp
import uk.gov.hmrc.agentregistration.shared.ApplicationReference
import uk.gov.hmrc.agentregistration.shared.testdata.agentapplication.ExpiryTransformations.*
import uk.gov.hmrc.agentregistration.testsupport.ISpec
import uk.gov.hmrc.agentregistration.testsupport.wiremock.stubs.AuditStubs

class AuditServiceSpec
extends ISpec:

  // `auditing.enabled` defaults to false in ISpec, which makes DefaultAuditConnector short-circuit and post nothing.
  override protected def configOverrides: Map[String, Any] = Map[String, Any](
    "auditing.enabled" -> true
  )

  private val auditService: AuditService = app.injector.instanceOf[AuditService]
  private given RequestHeader = tdAll.fakeBackendRequest

  val expiredApplication: AgentApplicationLlp = tdAll.agentApplicationLlp.afterGrsDataReceived.makeOverdue.makeExpired
  val applicationReference: ApplicationReference = expiredApplication.applicationReference

  "auditApplicationExpiry" - {

    "send the application reference and expiry reason" in:
      AuditStubs.stubAuditWrite()

      auditService.auditApplicationExpiry(
        applicationReference = applicationReference,
        expiryReason = ApplicationExpired.ExpiryReason.NotSubmitted
      )

      eventually:
        AuditStubs.verifyAuditSent(
          auditType = "ApplicationExpired",
          detail = Json.obj(
            "applicationReference" -> applicationReference.value,
            "expiryReason" -> "NotSubmitted"
          )
        )
  }

  "auditApplicationDeletion" - {

    "sends the application reference, deletion reason and who deleted it" in:
      AuditStubs.stubAuditWrite()

      auditService.auditApplicationDeletion(
        applicationReference = applicationReference,
        deletionReason = ApplicationDeleted.DeletionReason.expiredBeforeSubmission,
        deletedBy = ApplicationDeleted.DeletedBy.deletionScheduler
      )

      eventually:
        AuditStubs.verifyAuditSent(
          auditType = "ApplicationDeleted",
          detail = Json.obj(
            "applicationReference" -> applicationReference.value,
            "deletionReason" -> "expiredBeforeSubmission",
            "deletedBy" -> "deletionScheduler"
          )
        )
  }
