package com.pixubi.game

import org.junit.Assert.assertEquals
import org.junit.Test

class ClimateRulesTest {
    @Test fun seasonsFollowCalendar(){
        assertEquals(ClimateSeason.WINTER,ClimateRules.season(12))
        assertEquals(ClimateSeason.WINTER,ClimateRules.season(2))
        assertEquals(ClimateSeason.SPRING,ClimateRules.season(3))
        assertEquals(ClimateSeason.SUMMER,ClimateRules.season(8))
        assertEquals(ClimateSeason.AUTUMN,ClimateRules.season(11))
        assertEquals(ClimateSeason.SUMMER,ClimateRules.season(12,true))
    }
    @Test fun wmoWeatherMapping(){
        assertEquals(ClimateWeather.CLEAR,ClimateRules.weather(0))
        assertEquals(ClimateWeather.CLOUD,ClimateRules.weather(3))
        assertEquals(ClimateWeather.FOG,ClimateRules.weather(48))
        assertEquals(ClimateWeather.RAIN,ClimateRules.weather(65))
        assertEquals(ClimateWeather.SNOW,ClimateRules.weather(75))
        assertEquals(ClimateWeather.STORM,ClimateRules.weather(99))
    }
}
