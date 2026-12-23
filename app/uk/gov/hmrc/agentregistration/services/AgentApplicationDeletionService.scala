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
import uk.gov.hmrc.agentregistration.audit.ApplicationDeleted
import uk.gov.hmrc.agentregistration.audit.AuditService
import uk.gov.hmrc.agentregistration.repository.AgentApplicationRepo
import uk.gov.hmrc.agentregistration.repository.providedetails.llp.IndividualProvidedDetailsRepo
import uk.gov.hmrc.agentregistration.shared.AgentApplication
import uk.gov.hmrc.agentregistration.shared.ApplicationState
import uk.gov.hmrc.agentregistration.shared.util.ProcessInSequence
import uk.gov.hmrc.agentregistration.util.RequestAwareLogging
import uk.gov.hmrc.common.shared.util.SafeEquals.===

import javax.inject.Inject
import javax.inject.Singleton
import scala.concurrent.ExecutionContext
import scala.concurrent.Future

@Singleton
class AgentApplicationDeletionService @Inject() (
  agentApplicationRepo: AgentApplicationRepo,
  individualProvidedDetailsRepo: IndividualProvidedDetailsRepo,
  objectStoreService: ObjectStoreService,
  auditService: AuditService
)(using ec: ExecutionContext)
extends RequestAwareLogging:

  def processDeletions()(using RequestHeader): Future[Unit] =
    logger.info("Deleting applications: Started...")
    for
      agentApplications: Seq[AgentApplication] <- agentApplicationRepo.findExpiredDueForDeletion()
      _ = logger.info(s"Deleting applications: found ${agentApplications.size} due for deletion")
      deletedCount: Int <-
        ProcessInSequence
          .processAllInSequence(agentApplications)(process):
            case (throwable, agentApplication) => logger.error(s"Deleting applications: FAILED for ${agentApplication.applicationReference.value}", throwable)
      _ = logger.info(s"Deleting applications: deleted $deletedCount of ${agentApplications.size} DONE")
    yield ()

  private def process(agentApplication: AgentApplication)(using RequestHeader): Future[Unit] =
    if (agentApplication.isAfterSentForRisking)
      deleteWithIndividuals(
        agentApplication = agentApplication,
        deletionReason = makeDeletionReasonAfterSubmission(agentApplication),
        deletedBy = ApplicationDeleted.DeletedBy.deletionScheduler
      )
    else
      deleteWithIndividualsAndAmlsEvidence(agentApplication)

  private def makeDeletionReasonAfterSubmission(agentApplication: AgentApplication): ApplicationDeleted.DeletionReason =
    if (agentApplication.applicationState === ApplicationState.Expired)
      ApplicationDeleted.DeletionReason.expiredAfterFixableFailures
    else
      ApplicationDeleted.DeletionReason.afterNonFixableFailures

  def deleteWithIndividuals(
    agentApplication: AgentApplication,
    deletionReason: ApplicationDeleted.DeletionReason,
    deletedBy: ApplicationDeleted.DeletedBy
  )(using request: RequestHeader): Future[Unit] =
    for
      _ <- individualProvidedDetailsRepo.deleteByApplicationId(agentApplication.agentApplicationId)
      _ <- agentApplicationRepo
        .removeById(agentApplication.agentApplicationId)
        .map: _ =>
          auditService.auditApplicationDeletion(
            applicationReference = agentApplication.applicationReference,
            deletionReason = deletionReason,
            deletedBy = deletedBy
          )
    yield ()

  private def deleteWithIndividualsAndAmlsEvidence(agentApplication: AgentApplication)(using request: RequestHeader): Future[Unit] =
    for
      _ <- deleteAmlsEvidence(agentApplication)
      _ <- deleteWithIndividuals(
        agentApplication = agentApplication,
        deletionReason = ApplicationDeleted.DeletionReason.expiredBeforeSubmission, // this method is only called for unsubmitted applications
        deletedBy = ApplicationDeleted.DeletedBy.deletionScheduler
      )
    yield ()

  private def deleteAmlsEvidence(agentApplication: AgentApplication)(using request: RequestHeader): Future[Unit] =
    agentApplication.amlsDetails.flatMap(_.amlsEvidence) match
      case Some(amlsEvidence) => objectStoreService.deleteAmlsEvidence(amlsEvidence)
      case None => Future.successful(())
