package br.com.itzreal.folego.core

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceAdviceTest {
    @Test fun heatTakesPriority() = assertEquals(DeviceAdvice.HOT, advise(41f, 41f, true, 12f))
    @Test fun respectsUserThreshold() = assertEquals(DeviceAdvice.HOT, advise(38f, 38f, false, null))
    @Test fun missingReadingIsNotCool() = assertEquals(DeviceAdvice.UNKNOWN, advise(0f, 41f, false, null))
    @Test fun reportsLowMemoryEvenWithoutSensor() = assertEquals(DeviceAdvice.MEMORY, advise(0f, 41f, true, null))
    @Test fun pressureWithoutLowMemory() = assertEquals(DeviceAdvice.PRESSURE, advise(32f, 41f, false, 10f))
    @Test fun noPressureDataIsAllowed() = assertEquals(DeviceAdvice.NORMAL, advise(33f, 41f, false, null))
    @Test fun closeToThreshold() = assertEquals(DeviceAdvice.WARM, advise(39f, 41f, false, 0f))
}
