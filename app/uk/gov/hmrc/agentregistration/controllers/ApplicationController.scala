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

import play.api.libs.json.Json
import play.api.mvc.Action
import play.api.mvc.AnyContent
import play.api.mvc.ControllerComponents
import play.api.mvc.RequestHeader
import play.api.mvc.Result
import uk.gov.hmrc.agentregistration.action.Actions
import uk.gov.hmrc.agentregistration.action.AuthorisedRequest
import uk.gov.hmrc.agentregistration.audit.ApplicationDeleted.*
import uk.gov.hmrc.agentregistration.repository.AgentApplicationRepo
import uk.gov.hmrc.agentregistration.services.AgentApplicationDeletionService
import uk.gov.hmrc.agentregistration.shared.AgentApplication
import uk.gov.hmrc.agentregistration.shared.AgentApplicationFormat.restFormat
import uk.gov.hmrc.agentregistration.shared.AgentApplicationId
import uk.gov.hmrc.agentregistration.shared.ApplicationReference
import uk.gov.hmrc.agentregistration.shared.ApplicationState
import uk.gov.hmrc.agentregistration.shared.LinkId
import uk.gov.hmrc.agentregistration.shared.risking.RiskingOutcomeApplication.Approved
import uk.gov.hmrc.agentregistration.shared.risking.RiskingOutcomeApplication.FailedFixable
import uk.gov.hmrc.agentregistration.shared.risking.RiskingOutcomeApplication.FailedNonFixable
import uk.gov.hmrc.auth.core.AuthorisationException
import uk.gov.hmrc.common.shared.util.SafeEquals.=!=
import uk.gov.hmrc.common.shared.util.SafeEquals.===

import javax.inject.Inject
import javax.inject.Singleton
import scala.concurrent.Future

@Singleton()
class ApplicationController @Inject() (
  cc: ControllerComponents,
  actions: Actions,
  agentApplicationRepo: AgentApplicationRepo,
  agentApplicationDeletionService: AgentApplicationDeletionService
)
extends BackendController(cc):

  def findByInternalUserId: Action[AnyContent] = actions.authorised.async: (request: AuthorisedRequest[AnyContent]) =>
    agentApplicationRepo
      .findByInternalUserId(request.internalUserId)
      .map:
        case Some(agentApplication) => Ok(Json.toJson(agentApplication))
        case None => NoContent

  def upsertApplication: Action[AgentApplication] =
    actions
      .authorised
      .async(parse.json[AgentApplication]):
        implicit request =>
          val agentApplication: AgentApplication = request.body
          ensureInternalUserId(agentApplication)
          agentApplicationRepo
            .upsert(request.body)
            .map(_ => Ok(""))

  def deleteApplication(): Action[AnyContent] = actions.authorised.async: request =>
    given RequestHeader = request

    agentApplicationRepo
      .findByInternalUserId(request.internalUserId)
      .flatMap:
        case Some(agentApplication) =>
          def deleteApplicationWithReason(deletionReason: DeletionReason): Future[Result] = agentApplicationDeletionService
            .deleteWithIndividuals(
              agentApplication = agentApplication,
              deletionReason = deletionReason,
              deletedBy = DeletedBy.applicant
            )
            .map(_ => NoContent)

          agentApplication.riskingOutcomeApplication match
            case Some(FailedFixable(_, _, _)) if agentApplication.isExpired => deleteApplicationWithReason(DeletionReason.expiredAfterFixableFailures) // delete request from the expiry notification page
            case Some(FailedFixable(_, _, _)) => deleteApplicationWithReason(DeletionReason.afterFixableFailures) // delete request from the FixableFailure outcome page
            case Some(FailedNonFixable(_, _)) => deleteApplicationWithReason(DeletionReason.afterNonFixableFailures) // delete request from the NonFixableFailure outcome page
            case None if agentApplication.isExpired => deleteApplicationWithReason(DeletionReason.expiredBeforeSubmission) // delete request from the expiry notification page
            case None => deleteApplicationWithReason(DeletionReason.beforeSubmission) // delete request from the task list
            case Some(Approved(_)) => Future.successful(BadRequest("Cannot delete an approved application")) // this case should never happen - there are no options for users to delete these

        case None => Future.successful(NoContent)

  def findByLinkId(linkId: LinkId): Action[AnyContent] = Action.async: _ =>
    agentApplicationRepo
      .findByLinkId(linkId)
      .map:
        case Some(agentApplication) => Ok(Json.toJson(agentApplication))
        case None => NoContent

  def findById(agentApplicationId: AgentApplicationId): Action[AnyContent] = actions.individualAuthorised.async: _ =>
    agentApplicationRepo
      .findById(agentApplicationId)
      .map:
        case Some(agentApplication) => Ok(Json.toJson(agentApplication))
        case None => NoContent

  def findByApplicationReference(applicationReference: ApplicationReference): Action[AnyContent] = actions.default.async: _ =>
    agentApplicationRepo
      .findByApplicationReference(applicationReference)
      .map:
        case Some(agentApplication) => Ok(Json.toJson(agentApplication))
        case None => NoContent

  private def ensureInternalUserId(agentApplication: AgentApplication)(using request: AuthorisedRequest[?]): Unit =
    if agentApplication.internalUserId =!= request.internalUserId then
      throw AuthorisationException.fromString(
        s"InternalUserId in request body (${agentApplication.internalUserId.value}) does not match InternalUserId from enrolments (${request.internalUserId.value})"
      )
    else ()

  extension (agentApplication: AgentApplication)

    private def isExpired: Boolean = agentApplication.applicationState === ApplicationState.Expired
