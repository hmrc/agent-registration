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
import uk.gov.hmrc.agentregistration.repository.AgentApplicationRepo
import uk.gov.hmrc.agentregistration.shared.AgentApplication
import uk.gov.hmrc.agentregistration.shared.testdata.agentapplication.ExpiryTransformations.*
import uk.gov.hmrc.agentregistration.testsupport.ISpec

class FailedFixableExpiryServiceSpec
extends ISpec:

  private lazy val failedFixableExpiryService: FailedFixableExpiryService = app.injector.instanceOf[FailedFixableExpiryService]
  private lazy val agentApplicationRepo: AgentApplicationRepo = app.injector.instanceOf[AgentApplicationRepo]

  private given RequestHeader = tdAll.fakeBackendRequest

  "processExpiry expires an overdue failed fixable application, starting the grace period now" in:
    val overdue: AgentApplication = tdAll.agentApplicationLlp.afterRiskingCompletedFixable.makeCorrectiveActionLapsed
    agentApplicationRepo.upsert(overdue).futureValue

    failedFixableExpiryService.processExpiry().futureValue

    agentApplicationRepo.findById(overdue.agentApplicationId).futureValue.value shouldBe overdue.makeExpired
