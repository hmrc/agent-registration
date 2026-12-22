/*
 * Copyright 2025 HM Revenue & Customs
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

package uk.gov.hmrc.agentregistration.connectors.email

import play.api.libs.json.JsString
import play.api.libs.json.Writes

enum EmailTemplateId(val id: String):

  case ApplicationExpiryReminder
  extends EmailTemplateId("agent_registration_application_expiry_reminder")
  case ApplicationExpired
  extends EmailTemplateId("agent_registration_application_expired")
  case ApplicationDeleted
  extends EmailTemplateId("agent_registration_application_deleted")
  case ApplicationFixableFailureExpiryReminder
  extends EmailTemplateId("agent_registration_application_fixable_failure_expiry_reminder")
  case ApplicationFixableFailureExpired
  extends EmailTemplateId("agent_registration_application_fixable_failure_expired")

object EmailTemplateId:

  given Writes[EmailTemplateId] = Writes(emailTemplateId => JsString(emailTemplateId.id))
