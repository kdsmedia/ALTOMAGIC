package com.altomedia.altomagic

import com.altomedia.altomagic.model.Modules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1920dp-h1080dp-land-mdpi")
class ModulesTest {

    @Test
    fun deckPagesCoverEveryFxBlock() {
        assertEquals(25, Modules.ALL.size)
        assertEquals(24, Modules.FX_MODULES.size)
        assertEquals(3, Modules.PAGE_COUNT)
        Modules.PAGES.forEach { assertEquals(8, it.size) }
        assertEquals(Modules.FX_MODULES, Modules.PAGES.flatten())
        assertEquals(Modules.FX_MODULES.size, Modules.fxFoot(0).size + Modules.fxFoot(1).size + Modules.fxFoot(2).size)
    }

    @Test
    fun knobCountMatchesDspParamCount() {
        assertEquals(126, Modules.ALL.sumOf { it.params.size })
    }

    @Test
    fun mixGroupsResolveToRealPots() {
        for (module in Modules.ALL) {
            val ids = module.params.map { it.id }
            for (mixId in module.mixIds) {
                assertTrue("${module.id} declares unknown mix pot $mixId", mixId in ids)
            }
            assertEquals(module.params.size, module.mixParams.size + module.otherParams.size)
        }
        assertEquals(0, Modules.byId("gate").mixParams.size)
        assertEquals(2, Modules.byId("drive").mixParams.size)
        assertEquals(4, Modules.byId("global").mixParams.size)
    }

    @Test
    fun everyStompableModuleExposesMixOrLevel() {
        for (module in Modules.FX_MODULES) {
            if (module.id == "gate") continue
            assertTrue("${module.id} has no mix pot", module.mixParams.isNotEmpty())
        }
    }

    @Test
    fun defaultsStayInsideKnobTravel() {
        for (module in Modules.ALL) {
            for (param in module.params) {
                assertTrue(
                    "${module.id}.${param.id} default outside range",
                    param.default >= param.min && param.default <= param.max,
                )
            }
        }
    }
}
