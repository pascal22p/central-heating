package services

import java.time.{ Clock, Instant, LocalTime, ZoneOffset }
import scala.concurrent.{ ExecutionContext, Future }
import scala.concurrent.duration.*
import scala.concurrent.ExecutionContext.global

import uk.gov.hmrc.http.{ HeaderCarrier, UpstreamErrorResponse }

import org.mockito.stubbing.OngoingStubbing
import org.mockito.ArgumentMatchers.{ any, anyDouble, eq as eqTo }
import org.mockito.Mockito.*
import org.scalatestplus.mockito.MockitoSugar

import cats.data.EitherT
import config.AppConfig
import connectors.NestConnector
import models.{ HeatingOverride, ThermostatChange, ThermostatState }
import models.mqtt.TemperatureSensor
import models.nest.{ HvacStatus, NestDevice, ThermostatMode }
import queries.{ HeatingOverrideQueries, ThermostatStateQueries }
import testUtils.BaseSpec

class NestServiceSpec extends BaseSpec with MockitoSugar {

  given HeaderCarrier    = HeaderCarrier()
  given ExecutionContext = global

  private val activeTemperature  = 22.0
  private val standbyTemperature = 16.0
  private val minimumOn          = 10.minutes
  private val minimumOff         = 5.minutes

  private class Fixture(time: String = "12:00:00") {
    val now: Instant = Instant.parse(s"2026-01-01T${time}Z")
    val clock: Clock = Clock.fixed(now, ZoneOffset.UTC)

    val diningRoom = "zigbee2mqtt/dining-room-sensor1"
    val livingRoom = "zigbee2mqtt/living-room-sensor1"

    val mockAppConfig: AppConfig                      = mock[AppConfig]
    val mockNestConnector: NestConnector              = mock[NestConnector]
    val mockOverrideQueries: HeatingOverrideQueries   = mock[HeatingOverrideQueries]
    val mockThermostatQueries: ThermostatStateQueries = mock[ThermostatStateQueries]
    val mockDevicesService: DevicesService            = mock[DevicesService]

    when(mockAppConfig.heatingDemandActiveTemperatureCelsius).thenReturn(activeTemperature)
    when(mockAppConfig.heatingDemandStandbyTemperatureCelsius).thenReturn(standbyTemperature)
    when(mockAppConfig.heatingDemandMinimumOn).thenReturn(minimumOn)
    when(mockAppConfig.heatingDemandMinimumOff).thenReturn(minimumOff)
    when(mockOverrideQueries.getOverride).thenReturn(Future.successful(None))
    when(mockThermostatQueries.get(any[String]())).thenReturn(Future.successful(None))
    when(mockThermostatQueries.set(any[String](), any[ThermostatState](), any[Instant]())).thenReturn(Future.unit)
    when(mockNestConnector.setTemperature(anyDouble())(using any()))
      .thenReturn(EitherT.rightT[Future, UpstreamErrorResponse](()))
    when(mockDevicesService.getTemperatureSensors(using any())).thenReturn(
      Future.successful(Seq.empty)
    )
    when(mockAppConfig.gateFrom).thenReturn(LocalTime.of(5, 0))
    when(mockAppConfig.gateTo).thenReturn(LocalTime.of(9, 0))
    when(mockAppConfig.gateTarget).thenReturn(20.0)
    when(mockAppConfig.gateSensors).thenReturn(
      Set("zigbee2mqtt/dining-room-sensor1", "zigbee2mqtt/living-room-sensor1")
    )

    val sut = new NestService(
      mockAppConfig,
      mockNestConnector,
      mockDevicesService,
      mockOverrideQueries,
      mockThermostatQueries,
      clock
    )

    def givenThermostat(
        thermostatMode: ThermostatMode = ThermostatMode.HEAT,
        hvacStatus: HvacStatus
    ): OngoingStubbing[EitherT[Future, UpstreamErrorResponse, NestDevice]] =
      when(mockNestConnector.getDevice()(using any()))
        .thenReturn(
          EitherT.rightT[Future, UpstreamErrorResponse](
            NestDevice("Name", "deviceType", fakeNestTraits(thermostatMode = thermostatMode, hvacStatus = hvacStatus))
          )
        )

    def givenOverride(mode: HeatingOverride): OngoingStubbing[Future[Option[HeatingOverride]]] =
      when(mockOverrideQueries.getOverride).thenReturn(Future.successful(Some(mode)))

    /** The thermostat was last put in `state`, `ago` before now. */
    def givenLastChange(
        state: ThermostatState,
        ago: FiniteDuration
    ): OngoingStubbing[Future[Option[ThermostatChange]]] =
      when(mockThermostatQueries.get("Name"))
        .thenReturn(Future.successful(Some(ThermostatChange(state, now.minusSeconds(ago.toSeconds)))))

    def verifyTurnedOn(): EitherT[Future, UpstreamErrorResponse, Unit] =
      verify(mockNestConnector).setTemperature(eqTo(activeTemperature))(using any())

    def verifyTurnedOff(): EitherT[Future, UpstreamErrorResponse, Unit] =
      verify(mockNestConnector).setTemperature(eqTo(standbyTemperature))(using any())

    def verifyNotChanged(): EitherT[Future, UpstreamErrorResponse, Unit] =
      verify(mockNestConnector, never()).setTemperature(anyDouble())(using any())

    def verifyNothingStored(): Future[Unit] =
      verify(mockThermostatQueries, never()).set(any[String](), any[ThermostatState](), any[Instant]())

    def givenSensors(readings: (String, Double)*): OngoingStubbing[Future[Seq[TemperatureSensor]]] =
      when(mockDevicesService.getTemperatureSensors(using any())).thenReturn(
        Future.successful(readings.map((name, temperature) => TemperatureSensor(name, temperature, 50.0, 100.0)))
      )
  }

  "NestService.turnOn" should {

    "turn the heating on when it is off" in new Fixture {
      givenThermostat(hvacStatus = HvacStatus.OFF)

      sut.turnOn("test").value.futureValue mustBe Right(())

      verifyTurnedOn()
    }

    "store the new state with the current time" in new Fixture {
      givenThermostat(hvacStatus = HvacStatus.OFF)

      sut.turnOn("test").value.futureValue mustBe Right(())

      verify(mockThermostatQueries).set(eqTo("Name"), eqTo(ThermostatState.Heat), eqTo(now))
    }

    "do nothing when the heating is already on" in new Fixture {
      givenThermostat(hvacStatus = HvacStatus.HEATING)

      sut.turnOn("test").value.futureValue mustBe Right(())

      verifyNotChanged()
      verifyNothingStored()
    }

    "do nothing when the thermostat is not in HEAT mode" in new Fixture {
      givenThermostat(thermostatMode = ThermostatMode.OFF, hvacStatus = HvacStatus.OFF)

      sut.turnOn("test").value.futureValue mustBe Right(())

      verifyNotChanged()
    }

    "wait when the heating was turned off less than the minimum off time ago" in new Fixture {
      givenThermostat(hvacStatus = HvacStatus.OFF)
      givenLastChange(ThermostatState.Idle, 2.minutes)

      sut.turnOn("test").value.futureValue mustBe Right(())

      verifyNotChanged()
      verifyNothingStored()
    }

    "turn the heating on when it was turned off longer than the minimum off time ago" in new Fixture {
      givenThermostat(hvacStatus = HvacStatus.OFF)
      givenLastChange(ThermostatState.Idle, 6.minutes)

      sut.turnOn("test").value.futureValue mustBe Right(())

      verifyTurnedOn()
    }

    "not wait when the last recorded change was to heat" in new Fixture {
      givenThermostat(hvacStatus = HvacStatus.OFF)
      givenLastChange(ThermostatState.Heat, 1.minute)

      sut.turnOn("test").value.futureValue mustBe Right(())

      verifyTurnedOn()
    }

    "not store anything when the thermostat refuses the change" in new Fixture {
      givenThermostat(hvacStatus = HvacStatus.OFF)
      when(mockNestConnector.setTemperature(anyDouble())(using any()))
        .thenReturn(EitherT.leftT[Future, Unit](UpstreamErrorResponse("boom", 500)))

      sut.turnOn("test").value.futureValue mustBe Left(UpstreamErrorResponse("boom", 500))

      verifyNothingStored()
    }

    "turn the heating off instead when the override is idle" in new Fixture {
      givenOverride(HeatingOverride.Idle)
      givenThermostat(hvacStatus = HvacStatus.HEATING)

      sut.turnOn("test").value.futureValue mustBe Right(())

      verifyTurnedOff()
    }

    "turn the heating on when the override is heat, whatever the time since the last change" in new Fixture {
      givenOverride(HeatingOverride.Heat)
      givenThermostat(hvacStatus = HvacStatus.OFF)
      givenLastChange(ThermostatState.Idle, 1.minute)

      sut.turnOn("test").value.futureValue mustBe Right(())

      verifyTurnedOn()
    }
  }

  "NestService.turnOff" should {

    "turn the heating off when it is on" in new Fixture {
      givenThermostat(hvacStatus = HvacStatus.HEATING)

      sut.turnOff("test").value.futureValue mustBe Right(())

      verifyTurnedOff()
    }

    "store the new state with the current time" in new Fixture {
      givenThermostat(hvacStatus = HvacStatus.HEATING)

      sut.turnOff("test").value.futureValue mustBe Right(())

      verify(mockThermostatQueries).set(eqTo("Name"), eqTo(ThermostatState.Idle), eqTo(now))
    }

    "do nothing when the heating is already off" in new Fixture {
      givenThermostat(hvacStatus = HvacStatus.OFF)

      sut.turnOff("test").value.futureValue mustBe Right(())

      verifyNotChanged()
      verifyNothingStored()
    }

    "do nothing when the thermostat is not in HEAT mode" in new Fixture {
      givenThermostat(thermostatMode = ThermostatMode.OFF, hvacStatus = HvacStatus.HEATING)

      sut.turnOff("test").value.futureValue mustBe Right(())

      verifyNotChanged()
    }

    "wait when the heating was turned on less than the minimum on time ago" in new Fixture {
      givenThermostat(hvacStatus = HvacStatus.HEATING)
      givenLastChange(ThermostatState.Heat, 9.minutes)

      sut.turnOff("test").value.futureValue mustBe Right(())

      verifyNotChanged()
      verifyNothingStored()
    }

    "turn the heating off when it was turned on longer than the minimum on time ago" in new Fixture {
      givenThermostat(hvacStatus = HvacStatus.HEATING)
      givenLastChange(ThermostatState.Heat, 11.minutes)

      sut.turnOff("test").value.futureValue mustBe Right(())

      verifyTurnedOff()
    }

    "not wait when the last recorded change was to idle" in new Fixture {
      givenThermostat(hvacStatus = HvacStatus.HEATING)
      givenLastChange(ThermostatState.Idle, 1.minute)

      sut.turnOff("test").value.futureValue mustBe Right(())

      verifyTurnedOff()
    }

    "turn the heating on instead when the override is heat" in new Fixture {
      givenOverride(HeatingOverride.Heat)
      givenThermostat(hvacStatus = HvacStatus.OFF)

      sut.turnOff("test").value.futureValue mustBe Right(())

      verifyTurnedOn()
    }

    "turn the heating off when the override is idle, whatever the time since the last change" in new Fixture {
      givenOverride(HeatingOverride.Idle)
      givenThermostat(hvacStatus = HvacStatus.HEATING)
      givenLastChange(ThermostatState.Heat, 1.minute)

      sut.turnOff("test").value.futureValue mustBe Right(())

      verifyTurnedOff()
    }
  }

  "NestService.earliestStart" should {

    Seq(
      14.0 -> LocalTime.of(5, 0),
      16.0 -> LocalTime.of(5, 0),
      17.0 -> LocalTime.of(6, 0),
      17.5 -> LocalTime.of(6, 30),
      19.0 -> LocalTime.of(8, 0),
      20.0 -> LocalTime.of(9, 0),
      22.0 -> LocalTime.of(9, 0)
    ).foreach {
      case (indoor, expected) =>
        s"return $expected when it is $indoor degrees inside" in new Fixture {
          sut.earliestStart(indoor) mustBe expected
        }
    }
  }

  "NestService.turnOn with a gated start" should {

    "not turn the heating on before the earliest start" in new Fixture("05:59:00") {
      givenSensors(diningRoom -> 17.0)
      givenThermostat(hvacStatus = HvacStatus.OFF)

      sut.turnOn("test").value.futureValue mustBe Right(())

      verifyNotChanged()
      verifyNothingStored()
    }

    "turn the heating on at the earliest start" in new Fixture("06:00:00") {
      givenSensors(diningRoom -> 17.0)
      givenThermostat(hvacStatus = HvacStatus.OFF)

      sut.turnOn("test").value.futureValue mustBe Right(())

      verifyTurnedOn()
    }

    "use the colder of the two rooms" in new Fixture("06:00:00") {
      givenSensors(diningRoom -> 18.5, livingRoom -> 17.0)
      givenThermostat(hvacStatus = HvacStatus.OFF)

      sut.turnOn("test").value.futureValue mustBe Right(())

      verifyTurnedOn()
    }

    "ignore sensors which are not part of the gate" in new Fixture("07:00:00") {
      givenSensors(diningRoom -> 19.0, "zigbee2mqtt/other-sensor" -> 14.0)
      givenThermostat(hvacStatus = HvacStatus.OFF)

      sut.turnOn("test").value.futureValue mustBe Right(())

      verifyNotChanged()
    }

    "not turn the heating on before the gate opens, however cold it is" in new Fixture("04:59:00") {
      givenSensors(diningRoom -> 10.0)
      givenThermostat(hvacStatus = HvacStatus.OFF)

      sut.turnOn("test").value.futureValue mustBe Right(())

      verifyNotChanged()
    }

    "let a manual heat override through the gate" in new Fixture("05:00:00") {
      givenSensors(diningRoom -> 20.0)
      givenOverride(HeatingOverride.Heat)
      givenThermostat(hvacStatus = HvacStatus.OFF)

      sut.turnOn("test").value.futureValue mustBe Right(())

      verifyTurnedOn()
    }

    "turn the heating on when the sensors cannot be read" in new Fixture("05:00:00") {
      when(mockDevicesService.getTemperatureSensors(using any()))
        .thenReturn(Future.failed(new RuntimeException("boom")))
      givenThermostat(hvacStatus = HvacStatus.OFF)

      sut.turnOn("test").value.futureValue mustBe Right(())

      verifyTurnedOn()
    }

    "turn the heating on when no reading is from a gate sensor" in new Fixture("05:00:00") {
      givenSensors("zigbee2mqtt/other-sensor" -> 20.0)
      givenThermostat(hvacStatus = HvacStatus.OFF)

      sut.turnOn("test").value.futureValue mustBe Right(())

      verifyTurnedOn()
    }
  }
}
