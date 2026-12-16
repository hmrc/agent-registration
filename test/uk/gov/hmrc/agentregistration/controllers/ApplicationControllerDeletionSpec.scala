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

package uk.gov.hmrc.agentregistration.controllers

import play.api.http.Status
import play.api.libs.json.Json
import play.api.mvc.Request
import uk.gov.hmrc.agentregistration.audit.ApplicationDeleted
import uk.gov.hmrc.agentregistration.repository.AgentApplicationRepo
import uk.gov.hmrc.agentregistration.repository.providedetails.llp.IndividualProvidedDetailsRepo
import uk.gov.hmrc.agentregistration.shared.AgentApplication
import uk.gov.hmrc.agentregistration.shared.individual.IndividualProvidedDetails
import uk.gov.hmrc.agentregistration.testsupport.ControllerSpec
import uk.gov.hmrc.agentregistration.testsupport.wiremock.stubs.AuditStubs
import uk.gov.hmrc.agentregistration.testsupport.wiremock.stubs.AuthStubs
import uk.gov.hmrc.agentregistration.testsupport.wiremock.stubs.ObjectStoreStubs
import uk.gov.hmrc.agentregistration.util.RequestSupport.hc
import uk.gov.hmrc.http.HttpReads.Implicits.given
import uk.gov.hmrc.http.HttpResponse
import uk.gov.hmrc.http.StringContextOps

class ApplicationControllerDeletionSpec
extends ControllerSpec:

  // `auditing.enabled` defaults to false in ISpec, which makes DefaultAuditConnector short-circuit and post nothing.
  override protected def configOverrides: Map[String, Any] = Map[String, Any](
    "auditing.enabled" -> true
  )

  final case class ManualApplicationDeletedTestCase(
    name: String,
    agentApplication: AgentApplication,
    individualProvidedDetails: IndividualProvidedDetails,
    expectedAudit: Option[ApplicationDeleted]
  )

  val manualApplicationDeletedTestCases: Seq[ManualApplicationDeletedTestCase] = Seq(
    ManualApplicationDeletedTestCase(
      name = "using the delete button on the failed fixable outcome page",
      agentApplication = tdAll.agentApplicationLlp.afterRiskingCompletedFixable,
      individualProvidedDetails = tdAll.providedDetails.afterRiskedFixable,
      expectedAudit = Some(ApplicationDeleted(
        applicationReference = tdAll.agentApplicationLlp.afterRiskingCompletedFixable.applicationReference,
        deletionReason = ApplicationDeleted.DeletionReason.afterFixableFailures,
        deletedBy = ApplicationDeleted.DeletedBy.applicant
      ))
    ),
    ManualApplicationDeletedTestCase(
      name = "using the delete button on the failed non-fixable outcome page",
      agentApplication = tdAll.agentApplicationLlp.afterRiskingCompletedNonFixable,
      individualProvidedDetails = tdAll.providedDetails.afterRiskedNonFixable,
      expectedAudit = Some(ApplicationDeleted(
        applicationReference = tdAll.agentApplicationLlp.afterRiskingCompletedNonFixable.applicationReference,
        deletionReason = ApplicationDeleted.DeletionReason.afterNonFixableFailures,
        deletedBy = ApplicationDeleted.DeletedBy.applicant
      ))
    ),
    ManualApplicationDeletedTestCase(
      name = "using the delete button on the task list before submission",
      agentApplication = tdAll.agentApplicationLlp.afterAmlsCompleteWithEvidence,
      individualProvidedDetails = tdAll.providedDetails.afterStarted,
      expectedAudit = Some(ApplicationDeleted(
        applicationReference = tdAll.agentApplicationLlp.afterAmlsCompleteWithEvidence.applicationReference,
        deletionReason = ApplicationDeleted.DeletionReason.beforeSubmission,
        deletedBy = ApplicationDeleted.DeletedBy.applicant
      ))
    )
  )

  manualApplicationDeletedTestCases.foreach: testCase =>
    s"delete application deletes the application and individuals, leaves its AMLS evidence in object-store, and returns NO_CONTENT when ${testCase.name}" in:
      given Request[?] = tdAll.backendRequest
      AuditStubs.stubAuditWrite() // because we have turned auditing on for this spec we need to stub all requests
      AuthStubs.stubAuthorise()
      val agentApplicationRepo: AgentApplicationRepo = app.injector.instanceOf[AgentApplicationRepo]
      val individualProvidedDetailsRepo: IndividualProvidedDetailsRepo = app.injector.instanceOf[IndividualProvidedDetailsRepo]
      agentApplicationRepo.upsert(testCase.agentApplication).futureValue
      individualProvidedDetailsRepo.upsert(testCase.individualProvidedDetails).futureValue

      val response: HttpResponse =
        httpClient
          .delete(url"$baseUrl/agent-registration/application")
          .execute[HttpResponse]
          .futureValue

      response.status shouldBe Status.NO_CONTENT
      response.body shouldBe ""
      testCase.agentApplication.amlsDetails.flatMap(_.amlsEvidence) match
        case Some(amlsEvidence) => ObjectStoreStubs.verifyDeleteAmlsEvidence(amlsEvidence, count = 0)
        case None => ()
      agentApplicationRepo.findById(testCase.agentApplication.agentApplicationId).futureValue shouldBe None
      individualProvidedDetailsRepo.findForApplication(testCase.agentApplication.agentApplicationId).futureValue shouldBe empty
      AuthStubs.verifyAuthorise()
      testCase.expectedAudit.foreach: expectedAudit =>
        AuditStubs.verifyAuditSent(
          auditType = "ApplicationDeleted",
          detail = Json.obj(
            "applicationReference" -> expectedAudit.applicationReference.value,
            "deletionReason" -> expectedAudit.deletionReason.toString,
            "deletedBy" -> expectedAudit.deletedBy.toString
          )
        )

  "delete application returns NO_CONTENT when there is no application" in:
    given Request[?] = tdAll.backendRequest
    AuthStubs.stubAuthorise()
    AuditStubs.stubAuditWrite()
    val response: HttpResponse =
      httpClient
        .delete(url"$baseUrl/agent-registration/application")
        .execute[HttpResponse]
        .futureValue

    response.status shouldBe Status.NO_CONTENT
    response.body shouldBe ""
    AuthStubs.verifyAuthorise()
