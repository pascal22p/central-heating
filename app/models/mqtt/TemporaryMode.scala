package models.mqtt

import java.util.Locale

enum TemporaryMode derives CanEqual {
  case Disabled, Timer, Boost

  @SuppressWarnings(Array("org.wartremover.warts.ToString"))
  def toMqttString: String =
    toString.toLowerCase(Locale.ENGLISH)
}
