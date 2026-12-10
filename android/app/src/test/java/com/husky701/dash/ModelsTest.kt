package com.husky701.dash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class ModelsTest {
    private var now = 1_000L
    private val clock = { now }

    private fun run(seconds: Int, step: Long = 100, each: () -> Unit) {
        repeat((seconds * 1000 / step).toInt()) { now += step; each() }
    }

    @Test fun fuelBurnsAndLearnsFromFullFill() {
        val store = Store(null)
        val fuel = FuelModel(store, clock)
        fuel.fillUp(true, 0f)                                  // reference full tank
        run(600) { fuel.update(true, 5000, 80, 100f) }         // 10 min at 100 km/h
        assertTrue(fuel.litres < DashConfig.FUEL_TANK_L)
        assertEquals(16.7f, fuel.kmSinceFill, 0.2f)
        val est = fuel.usedSinceFill
        fuel.fillUp(true, est * 1.2f + 3f)                     // pumped more than estimated
        assertEquals(1, fuel.learnedFills)
        assertTrue(fuel.kRatio > 1f)
        assertEquals(DashConfig.FUEL_TANK_L, fuel.litres, 0.001f)
        // survives a restart
        assertEquals(1, FuelModel(store, clock).learnedFills)
    }

    @Test fun noFuelOnOverrun() {
        val fuel = FuelModel(Store(null), clock)
        val before = fuel.litres
        run(60) { fuel.update(true, 4000, 0, 60f) }
        assertEquals(before, fuel.litres, 0.0001f)
    }

    @Test fun simRideUsesSensibleFuel() {
        // the SIM ride should look like real riding on the Fuel page, not a drag race
        val parser = FrameParser(clock)
        val sim = Simulator(clock)
        val fuel = FuelModel(Store(null), clock)
        repeat(10 * DashConfig.SIM_LOOP_MS.toInt() / 20) {
            now += 20
            sim.update(parser)
            val t = parser.latest
            fuel.update(true, t.rpm, t.throttle, t.speedDkmh / 10f)
        }
        val l100 = fuel.usedSinceFill / fuel.kmSinceFill * 100f
        println("SIM ride: ${fuel.kmSinceFill} km, ${fuel.usedSinceFill} L, $l100 L/100")
        assertTrue("SIM ride uses $l100 L/100", l100 in 3f..12f)        // about 9.4: trail riding
    }

    @Test fun fuelWarnings() {
        val fuel = FuelModel(Store(null), clock)
        assertEquals(FuelModel.Warn.NONE, fuel.warn)            // full tank
        fuel.editOpen(0f); fuel.editToggleType()                 // PARTIAL fill to set the level
        fun setLitres(l: Float) {
            val f = FuelModel::class.java.getDeclaredField("litres"); f.isAccessible = true; f.setFloat(fuel, l)
        }
        setLitres(DashConfig.FUEL_TANK_L * 0.11f); assertTrue(fuel.warn != FuelModel.Warn.RED && fuel.warn != FuelModel.Warn.FLASH)
        setLitres(DashConfig.FUEL_TANK_L * 0.09f); assertEquals(FuelModel.Warn.RED, fuel.warn)
        setLitres(DashConfig.FUEL_TANK_L * 0.04f); assertEquals(FuelModel.Warn.FLASH, fuel.warn)
    }

    @Test fun fillEditorOpensWhileMoving() {
        val fuel = FuelModel(Store(null), clock)
        fuel.editOpen(30f)
        assertTrue(fuel.editing)
        assertFalse(fuel.editBlocked)
        fuel.editToggleType()                                  // PARTIAL
        fuel.editNext()
        fuel.editStepLitres(-100f); fuel.editStepLitres(2f)
        assertTrue(fuel.editNext())
        assertFalse(fuel.editing)
        // PARTIAL with a minus: fuel taken out
        val before = fuel.litres
        fuel.editOpen(0f); fuel.editToggleType(); fuel.editNext()
        fuel.editStepLitres(-100f)                              // stops at what's in the tank
        assertEquals(-before, fuel.editLitres, 0.001f)
        fuel.editStepLitres(before - 1f)                        // -1 L
        assertEquals(-1f, fuel.editLitres, 0.001f)
        assertTrue(fuel.editNext())
        assertEquals(before - 1f, fuel.litres, 0.001f)
        fuel.editOpen(0f); fuel.editStepLitres(-100f)          // FULL TANK never goes below 0
        assertEquals(0f, fuel.editLitres, 0.001f)
    }

    @Test fun simDataIsNotSaved() {
        val store = Store(null)
        store.persist = false
        val fuel = FuelModel(store, clock)
        fuel.fillUp(true, 10f)
        assertEquals(0, store.int("fuel.nLearn", 0))
        assertFalse(store.bool("fuel.fullRef", false))
    }

    @Test fun tripTodayClearsOnNewDay() {
        val trip = TripModel(Store(null), clock)
        run(60) { trip.update(true, 60f, 0f, 20000) }
        assertEquals(1f, trip.today.km, 0.05f)
        trip.update(true, 0f, 0f, 20001)
        assertEquals(0f, trip.today.km, 0.001f)
        assertEquals(1f, trip.sinceRefuel.km, 0.05f)
    }

    @Test fun batteryHealthFromCrank() {
        val b = BatteryMonitor(Store(null), clock)
        run(2) { b.update(true, 12.6f, 0) }
        run(1) { b.update(true, 9.2f, 300) }                   // cranking sag
        run(3) { b.update(true, 14.1f, 1500) }                 // running
        assertTrue(b.takeNewResult())
        assertEquals(BattHealth.WEAK, b.health)
        assertEquals(9.2f, b.lastMin, 0.01f)
    }

    @Test fun tpmsDecodersAndPairing() {
        // FOBO manufacturer data: last 4 bytes [.., temp+50, raw hi, raw lo], raw = batt code << 10 | kPa/10
        val raw = (30 shl 10) or 230                           // 2.30 bar, 3.0 V
        val fobo = TpmsDecoders.manufacturer(295, byteArrayOf(1, 2, (25 + 50).toByte(), (raw shr 8).toByte(), raw.toByte()), false)!!
        assertEquals("FOBO", fobo.type)
        assertEquals(2.30f, fobo.bar, 0.001f)
        assertEquals(25, fobo.tempC)
        assertEquals(3.0f, fobo.battV, 0.001f)
        assertNull(TpmsDecoders.manufacturer(76, byteArrayOf(1, 2, 3, 4), false))   // an Apple device

        val tpms = TpmsModel(Store(null), clock)
        tpms.onSensor("AA:BB:CC:DD:00:01", fobo, -50)
        tpms.onSensor("AA:BB:CC:DD:00:02", fobo.copy(bar = 1.2f), -70)
        tpms.pairOpen()
        tpms.pairAssign()                                       // strongest -> FRONT
        tpms.pairNext(); tpms.pairAssign()                      // next -> REAR
        assertFalse(tpms.pairing)
        assertEquals("00:01", tpms.front.tag)
        assertEquals(1.2f, tpms.rear.bar, 0.001f)
    }

    // ------------------------------------------------------------ Dash: taps and warnings
    private class FakePlatform : Dash.Platform {
        var level = -1f
        var maintenance = false
        override fun setBrightness(level: Float) { this.level = level }
        override fun exitForMaintenance() { maintenance = true }
        override val applianceText = "test"
        override var sourceName = "SIM"
        override var brightnessIndex = 2
        override var lowPowerManual = false
        override var phoneBatteryPct = 80
        var lowPowerApplied: Boolean? = null
        override fun applyLowPower(on: Boolean) { lowPowerApplied = on }
        override var showThrottle = true
        override var mapAppName = "MOTONAV"
        var split: Dash.MapApp? = null
        override fun openSplit(app: Dash.MapApp): String? { split = app; return null }
        override fun closeSplit() { split = null }
        var mapPages = 0
        override fun openMapPage(): String? { mapPages++; return null }
        var exited = false
        override fun exitApp() { exited = true }
        var beeps = 0
        override fun beep() { beeps++ }
        override var wifiSsid = ""
        override var wifiPass = ""
    }

    // ------------------------------------------------------------ CAN node update mode
    @Test fun nodeOtaPayloadMatchesNodeFormat() {
        val p = NodeOta.startPayload("Note10", "secret123")!!
        assertEquals(1, p[0].toInt())
        assertEquals(6, p[1].toInt())
        assertEquals("Note10", String(p, 2, 6, Charsets.UTF_8))
        assertEquals(9, p[8].toInt())
        assertEquals("secret123", String(p, 9, 9, Charsets.UTF_8))
        assertEquals(18, p.size)
        // open network: empty password is allowed
        assertEquals(9, NodeOta.startPayload("Note10", "")!!.size)
        assertEquals(listOf<Byte>(0), NodeOta.stopPayload.toList())
    }

    @Test fun nodeOtaRejectsBadWifiDetails() {
        assertEquals("NO WI-FI NAME", NodeOta.problem("", "secret123"))
        assertEquals("PASSWORD TOO SHORT", NodeOta.problem("Note10", "short"))
        assertEquals("WI-FI NAME TOO LONG", NodeOta.problem("x".repeat(33), "secret123"))
        assertEquals("PASSWORD TOO LONG", NodeOta.problem("Note10", "x".repeat(64)))
        assertNull(NodeOta.startPayload("Note10", "short"))
        assertTrue(NodeOta.active("ready 192.168.43.57"))
        assertTrue(NodeOta.active("updating 40%"))
        assertFalse(NodeOta.active("off: no upload within 10 min"))
        assertFalse(NodeOta.active(null))
        assertEquals("ready 192.168.1.50", NodeOta.statusText("ready 192.168.1.50".toByteArray()))
        assertNull(NodeOta.statusText("received".toByteArray()))
        assertEquals("unreadable (update the node by USB)", NodeOta.statusText(NodeOta.startPayload("WifiOne", "secret123")!!))
    }

    private fun makeDash(hour: Int = 12, platform: FakePlatform = FakePlatform()) =
        Dash(FrameParser(clock), Simulator(clock), null, null, Store(null), platform, clock,
            { LocalDateTime.of(2026, 11, 8, hour, 0) })

    @Test fun pagesCycleWithoutClock() {
        val p = FakePlatform().apply { mapAppName = "GOOGLE" }
        val d = makeDash(platform = p)
        val seen = mutableListOf<Dash.Page>()
        repeat(4) { seen.add(d.page); d.onTaps(1) }
        assertEquals(listOf("MAIN", "FUEL", "TRIP", "TYRES"), seen.map { it.name })
        assertEquals(Dash.Page.TYRES, d.page)                  // MAP is MotoNav, not a page...
        assertEquals(1, p.mapPages)                             // ...it opens full screen on its own
        assertNull(p.split)                                     // no strip, and the map app choice is untouched
        assertEquals("GOOGLE", p.mapAppName)
        d.swipe(1)                                              // swiping past it does the same
        assertEquals(Dash.Page.TYRES, d.page)
        assertEquals(2, p.mapPages)
        d.swipe(-1); d.swipe(-1); d.swipe(-1); d.swipe(-1)
        assertEquals(Dash.Page.DIAG, d.page)                    // DIAG: one swipe back from MAIN
    }

    @Test fun fillUpAmountTypedExactly() {
        val store = Store(null)
        val fuel = FuelModel(store, clock)
        fuel.editOpen(0f)
        fuel.editSetFull(false)                                 // AMOUNT
        fuel.editSetLitres(3.27f)
        assertEquals(3.27f, fuel.editLitres, 0.001f)
        fuel.editStepLitres(0.1f)
        assertEquals(3.37f, fuel.editLitres, 0.001f)
        fuel.editSetLitres(-999f)                               // can't take out more than is in the tank
        assertEquals(-fuel.litres, fuel.editLitres, 0.001f)
        fuel.editSetFull(true)                                  // FULL TANK: never below 0
        assertEquals(0f, fuel.editLitres, 0.001f)
        fuel.editSetLitres(Float.NaN)
        assertEquals(0f, fuel.editLitres, 0.001f)
    }

    @Test fun exitNeedsTwoTaps() {
        val p = FakePlatform()
        val d = makeDash(platform = p)
        d.exitPress()
        assertFalse(p.exited)
        assertTrue(d.exitArmed)
        d.exitPress()
        assertTrue(p.exited)
    }

    @Test fun splitScreenTaps() {
        val p = FakePlatform()
        val d = makeDash(platform = p)
        d.onTaps(4)                                             // Main: open split with MotoNav
        assertEquals(Dash.MapApp.MOTONAV, p.split)
        d.compact = true
        d.onTaps(1)                                             // no page change in the strip
        assertEquals(Dash.Page.MAIN, d.page)
        assertTrue(d.compactSwap)
        d.onTaps(2)                                             // switch to Google Maps, remembered
        assertEquals(Dash.MapApp.GOOGLE, p.split)
        assertEquals("GOOGLE", p.mapAppName)
        d.onTaps(4)
        assertNull(p.split)
    }

    /** Live source, frames fed straight into the parser (no BLE). */
    private fun liveDash(p: FakePlatform) = makeDash(platform = p.apply { sourceName = "LIVE" })

    private fun feed(d: Dash, flags: Int, rpm: Int = 0, seq: Int) =
        d.parser.feed(Telemetry(seq = (seq * DashConfig.BLE_SEQ_STEP) and 0xFF, rpm = rpm, flags = flags, vbatMv = 12600).encodeFrame())

    @Test fun keyOnBeepsTwiceThenEvery30s() {
        val p = FakePlatform()
        val d = liveDash(p)
        var i = 0
        val canOk = Telem.FLAG_CAN_OK or Telem.FLAG_KILL_RUN
        repeat(((DashConfig.KEYON_WARN_S + 1) * 25).toInt()) { now += 40; feed(d, canOk, seq = i++); d.tick() }
        assertTrue(d.canOk)
        assertEquals(Dash.AL_KEYON, d.alert?.id)
        assertEquals(1, p.beeps)                                // one double-beep when it shows
        repeat(29 * 25) { now += 40; feed(d, canOk, seq = i++); d.tick() }
        assertEquals(1, p.beeps)
        repeat(2 * 25) { now += 40; feed(d, canOk, seq = i++); d.tick() }
        assertEquals(2, p.beeps)                                // again 30 s later
        feed(d, canOk, rpm = 1300, seq = i++); now += 40; d.tick()  // engine started
        assertNull(d.alert)
    }

    @Test fun noCanDataMeansNoKeyOnWarning() {
        val p = FakePlatform()
        val d = liveDash(p)
        var i = 0
        repeat(((DashConfig.KEYON_WARN_S + 10) * 25).toInt()) { now += 40; feed(d, Telem.FLAG_KILL_RUN, seq = i++); d.tick() }
        assertTrue(d.alive)
        assertFalse(d.canOk)                                    // link up, bike bus silent: greyed out
        assertNull(d.alert)
        assertEquals(0, p.beeps)
    }

    @Test fun swipeChangesPageUnlessSheetOpen() {
        val d = makeDash()
        d.swipe(1); assertEquals(Dash.Page.FUEL, d.page)
        d.swipe(-1); d.swipe(-1); assertEquals(Dash.Page.DIAG, d.page)
        d.swipe(1)
        d.swipe(1)
        d.openFillUp()                                          // stopped: editor opens
        assertTrue(d.fuel.editing)
        d.swipe(1); assertEquals(Dash.Page.FUEL, d.page)        // sheet open: no page change
        d.fuel.editSetFull(false)
        d.fuel.editStepLitres(5f)
        d.saveFillUp()
        assertFalse(d.fuel.editing)
        d.compact = true
        d.swipe(1); assertEquals(Dash.Page.FUEL, d.page)        // strip: no pages
    }

    @Test fun nightDimsAndManualOverrides() {
        val p = FakePlatform()
        val d = makeDash(hour = 22, platform = p)
        now += 20; d.tick()
        assertEquals(DashConfig.NIGHT_LEVEL, p.level, 0.001f)
        d.onTaps(3)                                             // manual wins until day comes: 3/3 -> L/P,
        now += 20; d.tick()                                     // which keeps the 3/3 brightness
        assertEquals(DashConfig.BRIGHTNESS_LEVELS[2], p.level, 0.001f)
        d.onTaps(3)                                             // L/P -> 1/3
        now += 20; d.tick()
        assertEquals(DashConfig.BRIGHTNESS_LEVELS[0], p.level, 0.001f)
    }

    @Test fun lowPowerInBrightnessCycle() {
        val p = FakePlatform().apply { brightnessIndex = 0 }
        val d = makeDash(platform = p)
        now += 20; d.tick()
        assertEquals(false, p.lowPowerApplied)
        val seen = mutableListOf<String>()
        repeat(5) { seen.add(d.brightnessText); d.stepBrightness(); now += 20; d.tick() }
        assertEquals(listOf("1/3", "2/3", "3/3", "L/P", "1/3"), seen)
        d.stepBrightness(); d.stepBrightness()                      // 2/3 -> 3/3 -> L/P again
        now += 20; d.tick()
        assertTrue(d.lowPower)
        assertEquals(true, p.lowPowerApplied)
        assertTrue(p.lowPowerManual)                             // kept across restarts
        assertEquals(DashConfig.BRIGHTNESS_LEVELS[2], p.level, 0.001f)   // brightness untouched
    }

    @Test fun lowPowerComesOnBelow25Percent() {
        val p = FakePlatform().apply { brightnessIndex = 1 }
        val d = makeDash(platform = p)
        now += 20; d.tick()
        assertFalse(d.lowPower)
        p.phoneBatteryPct = 24
        now += 20; d.tick()
        assertTrue(d.lowPower)
        assertTrue(d.lowPowerAuto)
        assertEquals(true, p.lowPowerApplied)
        assertEquals(DashConfig.BRIGHTNESS_LEVELS[1], p.level, 0.001f)   // brightness untouched
        assertEquals("L/P", d.brightnessText)
        p.phoneBatteryPct = 27                                   // charging back up: stays on until 30 %
        now += 20; d.tick()
        assertTrue(d.lowPower)
        p.phoneBatteryPct = 30
        now += 20; d.tick()
        assertFalse(d.lowPower)
        assertEquals(false, p.lowPowerApplied)
        // stepped out by hand while low: stays off until the battery recovers and drops again
        p.phoneBatteryPct = 20
        now += 20; d.tick()
        assertTrue(d.lowPower)
        d.stepBrightness()
        now += 20; d.tick()
        assertFalse(d.lowPower)
        p.phoneBatteryPct = 18
        now += 20; d.tick()
        assertFalse(d.lowPower)
        p.phoneBatteryPct = 35; now += 20; d.tick()
        p.phoneBatteryPct = 22; now += 20; d.tick()
        assertTrue(d.lowPower)
    }

    @Test fun simRideRunsAllModels() {
        val d = makeDash()
        repeat(3500) { now += 20; d.tick() }                     // 70 s: one full scripted ride
        assertTrue(d.parser.stats.framesOk > 3000)
        assertTrue(d.fuel.usedSinceFill > 0f)
        assertTrue(d.trip.today.km > 0.2f)
    }
}
