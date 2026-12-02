package controllers

import javax.inject.Inject
import play.api.i18n.I18nSupport
import play.api.mvc.{ Action, AnyContent, BaseController, ControllerComponents }
import scala.concurrent.ExecutionContext

import uk.gov.hmrc.http.HeaderCarrier
import uk.gov.hmrc.play.http.HeaderCarrierConverter

import actions.AuthJourney
import models.mqtt.TemporaryMode
import services.{ DevicesService, MqttPublisherService }
import views.html.TrvsView

class TrvController @Inject() (
    val controllerComponents: ControllerComponents,
    authAction: AuthJourney,
    devicesService: DevicesService,
    mqttPublisherService: MqttPublisherService,
    trvsView: TrvsView
)(implicit ec: ExecutionContext)
    extends BaseController
    with I18nSupport {

  def index(): Action[AnyContent] = authAction.guestAccess.async { implicit authenticatedRequest =>
    given HeaderCarrier = HeaderCarrierConverter.fromRequest(authenticatedRequest)

    devicesService.getTrvs.map { trvs =>
      Ok(trvsView(trvs))
    }
  }

  def activateBoost(device: String): Action[AnyContent] =
    authAction.guestAccess.async { implicit authenticatedRequest =>
      given HeaderCarrier = HeaderCarrierConverter.fromRequest(authenticatedRequest)

      mqttPublisherService
        .updateTemporaryMode(
          device,
          duration = 30,
          mode = TemporaryMode.Boost,
          targetTemperature = BigDecimal(22)
        )
        .map { _ =>
          Redirect(controllers.routes.HomeController.index())
        }
    }

  def disableBoost(device: String): Action[AnyContent] =
    authAction.guestAccess.async { implicit authenticatedRequest =>
      given HeaderCarrier = HeaderCarrierConverter.fromRequest(authenticatedRequest)

      mqttPublisherService
        .updateTemporaryMode(
          device,
          duration = 30,
          mode = TemporaryMode.Disabled,
          targetTemperature = BigDecimal(22)
        )
        .map { _ =>
          Redirect(controllers.routes.HomeController.index())
        }
    }
}
