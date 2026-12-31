package com.aadil.novaupdater.community

import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

class CommunityCatalogTest {
    private val now = YearMonth.of(2026, 12)
    private fun phone(name: String, id: String = "remote", slug: String = "model") =
        DirectoryGroup(id, slug, name, true, null, null)

    @Test fun exactOfficialNameAndDatesOnly() {
        assertEquals(SupportState.ACTIVE, CommunityCatalog.support(phone("Xiaomi 14T Pro"), now).state)
        assertEquals("2029-09", CommunityCatalog.support(phone("Xiaomi 14T Pro"), now).until)
        assertEquals(SupportState.UNKNOWN, CommunityCatalog.support(phone("Xiaomi 14T Pro / Redmi K70"), now).state)
        assertEquals(SupportState.UNKNOWN, CommunityCatalog.support(phone("Xiaomi 14T Pro"), YearMonth.of(2029,9)).state)
        assertEquals(SupportState.UNKNOWN, CommunityCatalog.support(phone("Unknown 19"), now).state)
    }
    @Test fun declaredEolNotAbsenceFromSupportList() {
        assertEquals(SupportState.EOL, CommunityCatalog.support(phone("Mi 8"), now).state)
        assertEquals(CommunityCatalog.EOL_URL, CommunityCatalog.support(phone("Mi 8"), now).source)
        assertEquals(SupportState.EOL, CommunityCatalog.support(phone("MIX 2"), now).state)
        assertEquals(SupportState.UNKNOWN, CommunityCatalog.support(phone("Mi 8 Lite / Unknown"), now).state)
    }
    @Test fun mergeKeepsActualServerIdentity() {
        val real = phone("Mi 8", "uuid-room")
        val rows = CommunityCatalog.merge(listOf(real))
        val merged = rows.single { it.id == real.id }
        assertEquals(real.name, merged.name)
        assertEquals(real.slug, merged.slug)
        assertEquals(real.codename, merged.codename)
        assertTrue(merged.matches("dipper"))
        assertEquals(1, rows.count { it.name == "Mi 8" })
        assertTrue(rows.any { it.id == "local/android-17" })
        assertTrue(rows.any { it.id == "local/hyperos-4" })
    }
    @Test fun oneAmbiguousLiveNameCannotAbsorbSeveralDevices() {
        val collisions = mapOf(
            "Redmi 9" to setOf("cattail", "lancelot"),
            "Redmi Note 9 Pro" to setOf("curtana", "joyeuse"),
            "Pro+" to setOf("haydn", "ruby", "xaga"),
            "Redmi 1" to setOf("hm2013022", "hm2013023"),
            "Redmi 17 5G" to setOf("somalia", "steppe"),
        )
        for ((label, codes) in collisions) {
            val room = phone(label)
            val rows = CommunityCatalog.merge(listOf(room))
            assertEquals(label, room, rows.single { it.id == room.id })
            for (code in codes) {
                val local = rows.single { it.codename == code }
                assertTrue(code, local.id.startsWith("local/"))
                assertTrue(code, local.matches(label))
            }
        }
    }

    @Test fun exactHardwareMatchWinsAgainstEarlierMarketName() {
        val byName = phone("Mi 8", "name-only")
        val exact = phone("Actual room", "hardware", "source").copy(codename = "DIPPER")
        for (live in listOf(listOf(byName, exact), listOf(exact, byName))) {
            val rows = CommunityCatalog.merge(live)
            assertEquals(byName, rows.single { it.id == byName.id })
            val enriched = rows.single { it.id == exact.id }
            assertEquals(exact, enriched.copy(aliases = emptyList()))
            assertTrue(enriched.matches("Mi 8"))
            assertFalse(rows.any { it.id.startsWith("local/") && it.codename == "dipper" })
        }
    }

    @Test fun duplicateLiveNamesPreserveBothRoomsAndTheLocalSuggestion() {
        val one = phone("Mi 8", "one", "a")
        val two = phone("  MI  8 ", "two", "b").copy(codename = " ")
        for (live in listOf(listOf(one, two), listOf(two, one))) {
            val rows = CommunityCatalog.merge(live)
            assertEquals(live, rows.filterNot { it.id.startsWith("local/") })
            assertTrue(rows.single { it.codename == "dipper" }.id.startsWith("local/"))
        }
    }

    @Test fun sameMarketNameWithOneKnownCodeOnlyEnrichesThatCode() {
        val live = phone("Redmi 9").copy(codename = "lancelot")
        val rows = CommunityCatalog.merge(listOf(live))
        val room = rows.single { it.id == live.id }
        assertTrue(room.matches("Redmi 9 Prime"))
        assertFalse(room.matches("cattail"))
        assertTrue(rows.single { it.codename == "cattail" }.id.startsWith("local/"))
        assertEquals(1, rows.count { it.codename == "lancelot" })
    }

    @Test fun sharedHardwareDoesNotAcquireOneOfTwoFeaturedModelIds() {
        val rows = CommunityCatalog.curated
        assertEquals("local/device-malachite", rows.single { it.codename == "malachite" }.id)
        for (id in listOf("local/device-redmi-note-14-pro", "local/device-redmi-note-14-pro-5g")) {
            assertNull(rows.single { it.id == id }.codename)
        }
        assertEquals(rows.size, rows.map { it.id }.distinct().size)
    }

    @Test fun duplicateHardwareCodesNeverSelectAnArbitraryRoom() {
        val rooms = listOf(phone("One", "a").copy(codename = "dipper"),
            phone("Two", "b").copy(codename = "DIPPER"))
        val rows = CommunityCatalog.merge(rooms)
        assertEquals(rooms, rows.filterNot { it.id.startsWith("local/") })
        assertTrue(rows.any { it.id.startsWith("local/") && it.codename == "dipper" })
    }

    @Test fun categoriesAndSavedFilter() {
        val rows = CommunityCatalog.merge(emptyList())
        for (section in listOf(HubSection.ACTIVE, HubSection.EOL, HubSection.UNKNOWN, HubSection.ANDROID, HubSection.HYPEROS, HubSection.TOPICS))
            assertTrue(section.label, CommunityCatalog.filter(rows, section, "", emptySet(), "", now).isNotEmpty())
        val saved = setOf("local/android-17")
        assertEquals(saved, CommunityCatalog.filter(rows, HubSection.SAVED, "", saved, "", now).map { it.id }.toSet())
        assertTrue(CommunityCatalog.filter(rows, HubSection.ANDROID, "Android 17", emptySet(), "", now).size == 1)
    }
    @Test fun pagingKeepsMoreThanFirstTwoHundredRows() = runBlocking {
        val calls = mutableListOf<Int>()
        val data = readDirectoryPages { offset ->
            calls += offset
            JSONArray().apply {
                val count = if (offset == 0) 200 else 1
                repeat(count) { put(JSONObject().put("id", offset + it + 1)) }
            }
        }
        assertEquals(listOf(0, 200), calls)
        assertEquals(201, data.length())
        assertEquals(201, data.getJSONObject(200).getInt("id"))
    }
    @Test fun observedRomCodenamesAndHistoricalHoldersRemainDistinct() {
        val entries = CommunityDeviceRegistry.entries
        assertEquals(348, entries.size)
        assertEquals(entries.size, entries.map { it.code }.toSet().size)
        assertEquals(48, entries.count { it.ambiguous })
        assertTrue(entries.map { it.code }.containsAll(listOf("gemini", "prague", "rothko", "corot")))
        assertTrue(CommunityCatalog.curated.mapNotNull { it.codename }.containsAll(entries.map { it.code }))
        val ambiguous = CommunityDeviceRegistry.groups.first { it.name.contains("model unverified") }
        assertEquals(SupportState.UNKNOWN, CommunityCatalog.support(ambiguous, now).state)
    }
    @Test fun registeredAliasesAreSearchableWithoutInferringSupport() {
        val group = CommunityCatalog.curated.first { it.codename == "rothko" }
        assertTrue(group.matches("Redmi K70 Ultra"))
        assertTrue(group.matches("Xiaomi 14T Pro"))
        assertTrue(CommunityCatalog.brandMatches(group, "Redmi"))
        assertFalse(CommunityCatalog.brandMatches(group, "POCO"))
        assertEquals(SupportState.UNKNOWN, CommunityCatalog.support(group.copy(name="Xiaomi 14T Pro / Redmi K70 Ultra"), now).state)
    }
    @Test fun proposalNamespacesReserved() {
        assertTrue(CommunityCatalog.validateProposal("camera-talk", "Camera talk", "A topic"))
        for (slug in listOf("android-17", "hyperos-4", "device-mi8", "miui-legacy", "bad/name", "hyperos"))
            assertFalse(slug, CommunityCatalog.validateProposal(slug, "Fake group", ""))
    }
}
