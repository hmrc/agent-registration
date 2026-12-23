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

import play.api.http.Status
import play.api.libs.json.Json
import play.api.mvc.RequestHeader
import uk.gov.hmrc.agentregistration.audit.ApplicationDeleted.DeletedBy
import uk.gov.hmrc.agentregistration.audit.ApplicationDeleted.DeletionReason
import uk.gov.hmrc.agentregistration.repository.AgentApplicationRepo
import uk.gov.hmrc.agentregistration.repository.providedetails.llp.IndividualProvidedDetailsRepo
import uk.gov.hmrc.agentregistration.shared.AgentApplication
import uk.gov.hmrc.agentregistration.shared.AgentApplicationId
import uk.gov.hmrc.agentregistration.shared.amls.AmlsEvidence
import uk.gov.hmrc.agentregistration.shared.individual.IndividualProvidedDetails
import uk.gov.hmrc.agentregistration.shared.testdata.agentapplication.ExpiryTransformations.*
import uk.gov.hmrc.agentregistration.testsupport.ISpec
import uk.gov.hmrc.agentregistration.testsupport.wiremock.stubs.AuditStubs
import uk.gov.hmrc.agentregistration.testsupport.wiremock.stubs.ObjectStoreStubs

class AgentApplicationDeletionServiceSpec
extends ISpec:

  override protected def configOverrides: Map[String, Any] = Map[String, Any](
    "auditing.enabled" -> true
  )

  private lazy val agentApplicationDeletionService: AgentApplicationDeletionService = app.injector.instanceOf[AgentApplicationDeletionService]
  private lazy val agentApplicationRepo: AgentApplicationRepo = app.injector.instanceOf[AgentApplicationRepo]
  private lazy val individualProvidedDetailsRepo: IndividualProvidedDetailsRepo = app.injector.instanceOf[IndividualProvidedDetailsRepo]

  private given RequestHeader = tdAll.fakeBackendRequest

  private lazy val individualProvidedDetails: IndividualProvidedDetails = tdAll.providedDetails.afterStarted

  "processDeletions deletes an application sent the deletion email whose grace period has ended, together with its individuals" in:
    AuditStubs.stubAuditWrite()
    val deletionEmailSent: AgentApplication = tdAll.agentApplicationLlp.afterContactDetailsComplete.makeOverdue.makeExpiredEmailSent.makeDeletionEmailSent
    val agentApplicationId: AgentApplicationId = deletionEmailSent.agentApplicationId
    individualProvidedDetails.agentApplicationId shouldBe agentApplicationId withClue "precondition: the individual must belong to the application"
    agentApplicationRepo.upsert(deletionEmailSent).futureValue
    individualProvidedDetailsRepo.upsert(individualProvidedDetails).futureValue

    agentApplicationDeletionService.processDeletions().futureValue

    eventually:
      AuditStubs.verifyAuditSent(
        auditType = "ApplicationDeleted",
        detail = Json.obj(
          "applicationReference" -> deletionEmailSent.applicationReference.value,
          "deletionReason" -> DeletionReason.expiredBeforeSubmission,
          "deletedBy" -> DeletedBy.deletionScheduler
        )
      )

    agentApplicationRepo.findById(agentApplicationId).futureValue shouldBe None
    individualProvidedDetailsRepo.findForApplication(agentApplicationId).futureValue shouldBe empty

  private lazy val deletionEmailSentWithAmlsEvidence: AgentApplication =
    tdAll.agentApplicationLlp.afterAmlsCompleteWithEvidence.makeOverdue.makeExpiredEmailSent.makeDeletionEmailSent

  private lazy val amlsEvidence: AmlsEvidence = deletionEmailSentWithAmlsEvidence.getAmlsDetails.amlsEvidence.value

  "processDeletions deletes the AMLS evidence together with the application and its individuals" in:
    AuditStubs.stubAuditWrite()
    agentApplicationRepo.upsert(deletionEmailSentWithAmlsEvidence).futureValue
    individualProvidedDetailsRepo.upsert(individualProvidedDetails).futureValue
    ObjectStoreStubs.stubListAmlsEvidence(amlsEvidence)
    ObjectStoreStubs.stubDeleteAmlsEvidence(amlsEvidence)

    agentApplicationDeletionService.processDeletions().futureValue

    ObjectStoreStubs.verifyDeleteAmlsEvidence(amlsEvidence)
    agentApplicationRepo.findById(deletionEmailSentWithAmlsEvidence.agentApplicationId).futureValue shouldBe None
    individualProvidedDetailsRepo.findForApplication(deletionEmailSentWithAmlsEvidence.agentApplicationId).futureValue shouldBe empty
    eventually:
      AuditStubs.verifyAuditSent(
        auditType = "ApplicationDeleted",
        detail = Json.obj(
          "applicationReference" -> deletionEmailSentWithAmlsEvidence.applicationReference.value,
          "deletionReason" -> DeletionReason.expiredBeforeSubmission,
          "deletedBy" -> DeletedBy.deletionScheduler
        )
      )

  "processDeletions deletes the application and its individuals when the AMLS evidence is already gone from object-store" in:
    AuditStubs.stubAuditWrite()
    agentApplicationRepo.upsert(deletionEmailSentWithAmlsEvidence).futureValue
    individualProvidedDetailsRepo.upsert(individualProvidedDetails).futureValue
    ObjectStoreStubs.stubListAmlsEvidenceEmpty(amlsEvidence)

    agentApplicationDeletionService.processDeletions().futureValue

    ObjectStoreStubs.verifyDeleteAmlsEvidence(amlsEvidence, count = 0)
    agentApplicationRepo.findById(deletionEmailSentWithAmlsEvidence.agentApplicationId).futureValue shouldBe None
    individualProvidedDetailsRepo.findForApplication(deletionEmailSentWithAmlsEvidence.agentApplicationId).futureValue shouldBe empty
    eventually:
      AuditStubs.verifyAuditSent(
        auditType = "ApplicationDeleted",
        detail = Json.obj(
          "applicationReference" -> deletionEmailSentWithAmlsEvidence.applicationReference.value,
          "deletionReason" -> DeletionReason.expiredBeforeSubmission,
          "deletedBy" -> DeletedBy.deletionScheduler
        )
      )

  "processDeletions keeps the application and its individuals when deleting the AMLS evidence fails, so the next run retries" in:
    agentApplicationRepo.upsert(deletionEmailSentWithAmlsEvidence).futureValue
    individualProvidedDetailsRepo.upsert(individualProvidedDetails).futureValue
    ObjectStoreStubs.stubListAmlsEvidence(amlsEvidence)
    ObjectStoreStubs.stubDeleteAmlsEvidence(amlsEvidence, responseStatus = Status.INTERNAL_SERVER_ERROR)

    agentApplicationDeletionService.processDeletions().futureValue

    agentApplicationRepo.findById(deletionEmailSentWithAmlsEvidence.agentApplicationId).futureValue shouldBe Some(deletionEmailSentWithAmlsEvidence)
    individualProvidedDetailsRepo.findForApplication(deletionEmailSentWithAmlsEvidence.agentApplicationId).futureValue shouldBe List(individualProvidedDetails)
    AuditStubs.verifyNoAuditSent()

  "processDeletions deletes a failed non-fixable application but keeps its AMLS evidence" in:
    AuditStubs.stubAuditWrite()
    val failedNonFixable: AgentApplication = tdAll.agentApplicationLlp.afterRiskingCompletedNonFixableWithAmlsEvidence.makeCorrectiveActionLapsed
    failedNonFixable.getAmlsDetails.amlsEvidence.value shouldBe amlsEvidence withClue "precondition: the application must have AMLS evidence"
    agentApplicationRepo.upsert(failedNonFixable).futureValue
    individualProvidedDetailsRepo.upsert(individualProvidedDetails).futureValue

    agentApplicationDeletionService.processDeletions().futureValue

    ObjectStoreStubs.verifyDeleteAmlsEvidence(amlsEvidence, count = 0)
    agentApplicationRepo.findById(failedNonFixable.agentApplicationId).futureValue shouldBe None
    individualProvidedDetailsRepo.findForApplication(failedNonFixable.agentApplicationId).futureValue shouldBe empty
    eventually:
      AuditStubs.verifyAuditSent(
        auditType = "ApplicationDeleted",
        detail = Json.obj(
          "applicationReference" -> failedNonFixable.applicationReference.value,
          "deletionReason" -> DeletionReason.afterNonFixableFailures,
          "deletedBy" -> DeletedBy.deletionScheduler
        )
      )

  "processDeletions deletes an expired failed fixable application but keeps its AMLS evidence" in:
    AuditStubs.stubAuditWrite()
    val expiredFailedFixable: AgentApplication =
      tdAll.agentApplicationLlp.afterRiskingCompletedFixableWithAmlsEvidence.makeCorrectiveActionLapsed.makeExpired.makeDueForDeletion
    expiredFailedFixable.getAmlsDetails.amlsEvidence.value shouldBe amlsEvidence withClue "precondition: the application must have AMLS evidence"
    agentApplicationRepo.upsert(expiredFailedFixable).futureValue
    individualProvidedDetailsRepo.upsert(individualProvidedDetails).futureValue

    agentApplicationDeletionService.processDeletions().futureValue

    ObjectStoreStubs.verifyDeleteAmlsEvidence(amlsEvidence, count = 0)
    agentApplicationRepo.findById(expiredFailedFixable.agentApplicationId).futureValue shouldBe None
    individualProvidedDetailsRepo.findForApplication(expiredFailedFixable.agentApplicationId).futureValue shouldBe empty
    eventually:
      AuditStubs.verifyAuditSent(
        auditType = "ApplicationDeleted",
        detail = Json.obj(
          "applicationReference" -> expiredFailedFixable.applicationReference.value,
          "deletionReason" -> DeletionReason.expiredAfterFixableFailures,
          "deletedBy" -> DeletedBy.deletionScheduler
        )
      )
