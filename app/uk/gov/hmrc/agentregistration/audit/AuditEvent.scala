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

import play.api.libs.json.Format
import play.api.libs.json.Json
import play.api.libs.json.OWrites
import uk.gov.hmrc.agentregistration.audit.ApplicationDeleted.DeletedBy
import uk.gov.hmrc.agentregistration.audit.ApplicationDeleted.DeletionReason
import uk.gov.hmrc.agentregistration.audit.ApplicationExpired.ExpiryReason
import uk.gov.hmrc.agentregistration.shared.ApplicationReference
import uk.gov.hmrc.common.shared.util.JsonFormatsFactory

sealed trait AuditEvent:

  val applicationReference: ApplicationReference
  val auditType: String = this.getClass.getSimpleName

final case class ApplicationExpired(
  applicationReference: ApplicationReference,
  expiryReason: ExpiryReason
)
extends AuditEvent

object ApplicationExpired:

  given OWrites[ApplicationExpired] = Json.writes[ApplicationExpired]

  enum ExpiryReason:

    case NotSubmitted
    case FixableFailuresNotResubmitted

  object ExpiryReason:
    given Format[ExpiryReason] = JsonFormatsFactory.makeEnumFormat[ExpiryReason]

final case class ApplicationDeleted(
  applicationReference: ApplicationReference,
  deletionReason: DeletionReason,
  deletedBy: DeletedBy
)
extends AuditEvent

object ApplicationDeleted:

  given OWrites[ApplicationDeleted] = Json.writes[ApplicationDeleted]

  enum DeletionReason:

    case expiredBeforeSubmission
    case beforeSubmission
    case expiredAfterFixableFailures
    case afterFixableFailures
    case afterNonFixableFailures

  object DeletionReason:
    given Format[DeletionReason] = JsonFormatsFactory.makeEnumFormat[DeletionReason]

  enum DeletedBy:

    case applicant
    case deletionScheduler

  object DeletedBy:
    given Format[DeletedBy] = JsonFormatsFactory.makeEnumFormat[DeletedBy]
