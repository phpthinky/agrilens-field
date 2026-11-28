package com.agrilens.field.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FarmSizeTest {
    @Test fun bothSizes() =
        assertEquals("Registered 1.05 ha · Map 0.98 ha (6.8% smaller)", FarmSize.describe("1.0500", 0.9787))

    @Test fun mapLarger() =
        assertEquals("Registered 1.00 ha · Map 1.25 ha (25.0% larger)", FarmSize.describe("1.0000", 1.25))

    @Test fun matching() =
        assertEquals("Registered 0.98 ha · Map 0.98 ha (matches)", FarmSize.describe("0.9787", 0.9787))

    @Test fun registeredOnly() = assertEquals("Registered 5.10 ha", FarmSize.describe("5.1000", null))

    @Test fun mapOnlySmallPlot() = assertEquals("Map 0.0450 ha", FarmSize.describe(null, 0.045))

    @Test fun neither() {
        assertNull(FarmSize.describe(null, null))
        assertNull(FarmSize.describe("", 0.0))
    }
}
