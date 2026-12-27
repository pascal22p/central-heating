package config

import java.time.LocalTime
import javax.inject.Inject
import play.api.Configuration
import scala.annotation.unused
import scala.concurrent.duration.FiniteDuration

import models.mqtt.SystemMode

class AppConfig @Inject() (configuration: Configuration) {
  @unused
  private def baseUrl(serviceName: String): String = {
    val servicesRoot = "microservice.services"
    val protocol     = configuration.getOptional[String](s"$servicesRoot.$serviceName.protocol").getOrElse("http")
    val host         = configuration.get[String](s"$servicesRoot.$serviceName.host")
    val port         = configuration.get[Int](s"$servicesRoot.$serviceName.port")
    s"$protocol://$host:$port"
  }

  val appName: String    = configuration.get[String]("appName")
  val commitHash: String = sys.props.getOrElse("git.commit.hash", "unknown")

  lazy val apiBearerToken: String =
    configuration.get[String]("api.bearer-token")

  lazy val cacheQueriesTtl: Int =
    configuration.get[Int]("db-options.cache-queries.ttlInMinutes")

  lazy val nestClientId: String =
    configuration.get[String]("microservice.services.nest.client-id")

  lazy val nestClientSecret: String =
    configuration.get[String]("microservice.services.nest.client-secret")

  lazy val nestProjectId: String =
    configuration.get[String]("microservice.services.nest.project-id")

  lazy val nestDeviceId: String =
    configuration.get[String]("microservice.services.nest.device-id")

  lazy val nestRedirectUri: String =
    configuration.get[String]("microservice.services.nest.redirect-uri")

  lazy val nestApiHost: String =
    configuration.get[String]("microservice.services.nest.api-host")

  lazy val nestRateLimit: Double =
    configuration.get[Double]("microservice.services.nest.rate-limit")

  lazy val googleTokenHost: String =
    configuration.get[String]("microservice.services.nest.google-token-host")

  lazy val nestAuthHost: String =
    configuration.get[String]("microservice.services.nest.auth-host")

  lazy val graphiteHost: String =
    configuration.get[String]("microservice.services.graphite.host")

  lazy val graphitePort: Int =
    configuration.get[Int]("microservice.services.graphite.port")

  lazy val graphitePrefix: String =
    configuration.get[String]("microservice.services.graphite.prefix")

  lazy val graphiteConnectTimeoutMs: Int =
    configuration.get[Int](
      "microservice.services.graphite.connect-timeout-ms"
    )

  lazy val graphiteReadTimeoutMs: Int =
    configuration.get[Int](
      "microservice.services.graphite.read-timeout-ms"
    )

  lazy val mqttBrokerUrl: String =
    configuration.get[String](
      "microservice.services.mqtt.broker-url"
    )

  lazy val mqttClientId: String =
    configuration.get[String](
      "microservice.services.mqtt.client-id"
    )

  lazy val nestSchedulerStartDelayInSeconds: Int =
    configuration.get[Int](
      "scheduler.nest.startDelayInSeconds"
    )

  lazy val nestSchedulerIntervalInSeconds: Int =
    configuration.get[Int](
      "scheduler.nest.intervalInSeconds"
    )

  lazy val nestSchedulerTimeoutInSeconds: Int =
    configuration.get[Int](
      "scheduler.nest.timeoutInSeconds"
    )

  lazy val trvDevices: Set[String] =
    configuration
      .get[String](
        "microservice.services.mqtt.trv-devices"
      )
      .split(",")
      .toSet

  @SuppressWarnings(Array("org.wartremover.warts.EnumValueOf"))
  lazy val trvSystemMode: SystemMode =
    SystemMode.valueOf(
      configuration.get[String](
        "microservice.services.mqtt.trv-heating-mode"
      )
    )

  lazy val temperatureDevices: Set[String] =
    configuration
      .get[String](
        "microservice.services.mqtt.temperature-devices"
      )
      .split(",")
      .toSet

  lazy val temperatureSensorMapping: Map[String, List[String]] =
    configuration
      .get[String]("temperature-sensor-mapping")
      .split(",")
      .iterator
      .flatMap(_.split(":", 2) match {
        case Array(key, value) if key.nonEmpty && value.nonEmpty =>
          Some(key.trim -> value.trim)
        case _ =>
          None
      })
      .toList
      .groupMap(_._1)(_._2)

  lazy val sensorControlIsEnabled: Boolean =
    configuration.get[Boolean](
      "heating-demand.sensorControlIsEnabled"
    )

  lazy val trvControlIsEnabled: Boolean =
    configuration.get[Boolean](
      "heating-demand.trvControlIsEnabled"
    )

  lazy val heatingDemandActiveTemperatureCelsius: Double =
    configuration.get[Double]("heating-demand.active-temperature-celsius")

  lazy val heatingDemandStandbyTemperatureCelsius: Double =
    configuration.get[Double]("heating-demand.standby-temperature-celsius")

  lazy val heatingControlIsEnabled: Boolean =
    configuration.get[Boolean]("heating-demand.isEnabled")

  lazy val heatingDemandMinimumOn: FiniteDuration =
    configuration.get[FiniteDuration]("heating-demand.minimum-on")

  lazy val heatingDemandMinimumOff: FiniteDuration =
    configuration.get[FiniteDuration]("heating-demand.minimum-off")

  lazy val gateSensors: Set[String] = configuration
    .get[String](
      "heating-demand.gated-startup.sensors"
    )
    .split(",")
    .map(_.trim)
    .filter(_.nonEmpty)
    .toSet

  lazy val gateFrom: LocalTime =
    LocalTime.parse(configuration.get[String]("heating-demand.gated-startup.from"))
  lazy val gateTo: LocalTime =
    LocalTime.parse(configuration.get[String]("heating-demand.gated-startup.to"))
  lazy val gateTarget: Double =
    configuration.get[Double]("heating-demand.gated-startup.target")
  require(gateFrom.isBefore(gateTo), s"gated-startup.from ($gateFrom) must be before to ($gateTo)")
  require(gateTarget > 16.0, s"Target temperature must be higher than 16")

}
