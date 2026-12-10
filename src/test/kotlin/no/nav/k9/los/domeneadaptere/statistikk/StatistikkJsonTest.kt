package no.nav.k9.los.domeneadaptere.statistikk

import com.fasterxml.jackson.annotation.JsonInclude
import no.nav.k9.los.domeneadaptere.statistikk.avp.AvpBehandling
import no.nav.k9.los.domeneadaptere.statistikk.k9.K9Behandling
import no.nav.k9.los.domeneadaptere.statistikk.ung.UngBehandling
import no.nav.k9.los.forvaltning.ForvaltningSensitiveObjectMapper
import no.nav.k9.los.infrastruktur.utils.LosObjectMapper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime

class StatistikkJsonTest {
    private val objectMapper = LosObjectMapper.instance

    @Test
    fun `UNG includes all fields with null values using both serializers`() {
        val behandling = UngBehandling(
            saksnummer = "sak-ung-1",
            ytelseType = "UNG",
            behandlingId = "behandling-ung-1",
            søkersAktørId = Aktør(1234567890L, "Søker", "Søker"),
            funksjonellTid = OffsetDateTime.parse("2025-01-02T03:04:05+01:00"),
            tekniskTid = null,
            mottattDato = LocalDateTime.parse("2025-01-03T04:05:06"),
            registrertDato = null,
            vedtaksDato = LocalDate.parse("2025-01-04"),
            behandlingType = "INNVILGELSE",
            behandlingTypeBeskrivelse = null,
            behandlingStatus = "AVSLUTTET",
            behandlingStatusBeskrivelse = "Ferdig behandlet",
            resultat = "INNVILGET",
            resultatBeskrivelse = null,
            vedtakId = "vedtak-ung-1",
            utenlandssak = null,
            beslutter = "beslutter-ung",
            saksbehandler = null,
            ansvarligEnhetKode = null,
            totrinnsbehandling = true,
            helautomatiskBehandlet = null,
            avsender = "K9los",
            relatertBehandlingId = null,
            relatertBehandlingFagsystem = "ung-sak",
            oversendtKlageinstans = LocalDateTime.parse("2025-01-05T06:07:08"),
        )
        val expectedJson = """
            {
              "saksnummer": "sak-ung-1",
              "ytelseType": "UNG",
              "behandlingId": "behandling-ung-1",
              "søkersAktørId": {
                "aktorId": 1234567890,
                "rolle": "Søker",
                "rolleBeskrivelse": "Søker"
              },
              "funksjonellTid": "2025-01-02T03:04:05+01:00",
              "tekniskTid": null,
              "mottattDato": "2025-01-03T04:05:06",
              "registrertDato": null,
              "vedtaksDato": "2025-01-04",
              "behandlingType": "INNVILGELSE",
              "behandlingTypeBeskrivelse": null,
              "behandlingStatus": "AVSLUTTET",
              "behandlingStatusBeskrivelse": "Ferdig behandlet",
              "resultat": "INNVILGET",
              "resultatBeskrivelse": null,
              "vedtakId": "vedtak-ung-1",
              "utenlandssak": null,
              "beslutter": "beslutter-ung",
              "saksbehandler": null,
              "ansvarligEnhetKode": null,
              "totrinnsbehandling": true,
              "helautomatiskBehandlet": null,
              "avsender": "K9los",
              "relatertBehandlingId": null,
              "relatertBehandlingFagsystem": "ung-sak",
              "oversendtKlageinstans": "2025-01-05T06:07:08"
            }
        """.trimIndent()

        assertJsonEquals(expectedJson, objectMapper.writeValueAsString(behandling))
        assertJsonEquals(expectedJson, behandling.toJson())
        val mapperExcludingNullsByDefault =
            objectMapper.copy().setSerializationInclusion(JsonInclude.Include.NON_NULL)
        assertJsonEquals(expectedJson, mapperExcludingNullsByDefault.writeValueAsString(behandling))
    }

    @Test
    fun `AVP includes all fields with null values using both serializers`() {
        val behandling = AvpBehandling(
            saksnummer = "sak-avp-1",
            ytelseType = "AVP",
            behandlingId = "behandling-avp-1",
            søkersAktørId = Aktør(9876543210L, "Søker", "Søker aktivitetspenger"),
            funksjonellTid = null,
            tekniskTid = OffsetDateTime.parse("2025-02-03T04:05:06+01:00"),
            mottattDato = null,
            registrertDato = LocalDateTime.parse("2025-02-04T05:06:07"),
            vedtaksDato = LocalDate.parse("2025-02-05"),
            behandlingType = null,
            behandlingTypeBeskrivelse = "Aktivitetspenger",
            behandlingStatus = "UNDER_BEHANDLING",
            behandlingStatusBeskrivelse = null,
            resultat = null,
            resultatBeskrivelse = "Innvilget aktivitetspenger",
            vedtakId = null,
            utenlandssak = false,
            beslutter = null,
            saksbehandler = "saksbehandler-avp",
            ansvarligEnhetKode = "4567",
            totrinnsbehandling = null,
            helautomatiskBehandlet = null,
            avsender = "K9los",
            relatertBehandlingId = "relatert-avp-1",
            relatertBehandlingFagsystem = null,
            oversendtKlageinstans = null,
        )
        val expectedJson = """
            {
              "saksnummer": "sak-avp-1",
              "ytelseType": "AVP",
              "behandlingId": "behandling-avp-1",
              "søkersAktørId": {
                "aktorId": 9876543210,
                "rolle": "Søker",
                "rolleBeskrivelse": "Søker aktivitetspenger"
              },
              "funksjonellTid": null,
              "tekniskTid": "2025-02-03T04:05:06+01:00",
              "mottattDato": null,
              "registrertDato": "2025-02-04T05:06:07",
              "vedtaksDato": "2025-02-05",
              "behandlingType": null,
              "behandlingTypeBeskrivelse": "Aktivitetspenger",
              "behandlingStatus": "UNDER_BEHANDLING",
              "behandlingStatusBeskrivelse": null,
              "resultat": null,
              "resultatBeskrivelse": "Innvilget aktivitetspenger",
              "vedtakId": null,
              "utenlandssak": false,
              "beslutter": null,
              "saksbehandler": "saksbehandler-avp",
              "ansvarligEnhetKode": "4567",
              "totrinnsbehandling": null,
              "helautomatiskBehandlet": null,
              "avsender": "K9los",
              "relatertBehandlingId": "relatert-avp-1",
              "relatertBehandlingFagsystem": null,
              "oversendtKlageinstans": null
            }
        """.trimIndent()

        assertJsonEquals(expectedJson, objectMapper.writeValueAsString(behandling))
        assertJsonEquals(expectedJson, behandling.toJson())
        val mapperExcludingNullsByDefault =
            objectMapper.copy().setSerializationInclusion(JsonInclude.Include.NON_NULL)
        assertJsonEquals(expectedJson, mapperExcludingNullsByDefault.writeValueAsString(behandling))
    }

    @Test
    fun `UNG censor masks unit while preserving actor caseworkers and null fields`() {
        val behandling = UngBehandling(
            saksnummer = "sak-censor-ung",
            ytelseType = "UNG",
            behandlingId = "behandling-censor-ung",
            søkersAktørId = Aktør(123456789L, "Sensitive rolle", "Sensitive rollebeskrivelse"),
            beslutter = null,
            saksbehandler = "sensitive-saksbehandler",
            ansvarligEnhetKode = null,
            helautomatiskBehandlet = null,
        )

        val censored = SensitiveFieldCensor.censor(behandling)

        assertEquals(behandling.søkersAktørId, censored.søkersAktørId)
        assertEquals(behandling.beslutter, censored.beslutter)
        assertEquals(behandling.saksbehandler, censored.saksbehandler)
        assertEquals("2103", censored.ansvarligEnhetKode)
        val expectedJson = """
            {
              "saksnummer": "sak-censor-ung",
              "ytelseType": "UNG",
              "behandlingId": "behandling-censor-ung",
              "søkersAktørId": {
                "aktorId": 123456789,
                "rolle": "Sensitive rolle",
                "rolleBeskrivelse": "Sensitive rollebeskrivelse"
              },
              "funksjonellTid": null,
              "tekniskTid": null,
              "mottattDato": null,
              "registrertDato": null,
              "vedtaksDato": null,
              "behandlingType": null,
              "behandlingTypeBeskrivelse": null,
              "behandlingStatus": null,
              "behandlingStatusBeskrivelse": null,
              "resultat": null,
              "resultatBeskrivelse": null,
              "vedtakId": null,
              "utenlandssak": null,
              "beslutter": null,
              "saksbehandler": "sensitive-saksbehandler",
              "ansvarligEnhetKode": "2103",
              "totrinnsbehandling": null,
              "helautomatiskBehandlet": null,
              "avsender": null,
              "relatertBehandlingId": null,
              "relatertBehandlingFagsystem": null,
              "oversendtKlageinstans": null
            }
        """.trimIndent()

        assertJsonEquals(expectedJson, objectMapper.writeValueAsString(censored))
    }

    @Test
    fun `AVP censor masks unit while preserving actor caseworkers and null fields`() {
        val behandling = AvpBehandling(
            saksnummer = "sak-censor-avp",
            behandlingId = "behandling-censor-avp",
            søkersAktørId = Aktør(444555666L, "Sensitive rolle AVP", "Sensitive beskrivelse AVP"),
            beslutter = null,
            saksbehandler = "sensitive-saksbehandler-avp",
            ansvarligEnhetKode = "8420",
            helautomatiskBehandlet = null,
        )

        val censored = SensitiveFieldCensor.censor(behandling)
        val expected = behandling.copy(ansvarligEnhetKode = "2103")

        assertEquals(expected, censored)
        assertJsonEquals(objectMapper.writeValueAsString(expected), objectMapper.writeValueAsString(censored))
    }

    @Test
    fun `forvaltning mapper hides unit while preserving UNG and AVP actor and caseworkers`() {
        val ung = UngBehandling(
            saksnummer = "sak-log-ung",
            behandlingId = "behandling-log-ung",
            søkersAktørId = Aktør(111222333L, "Sensitive rolle UNG", "Sensitive beskrivelse UNG"),
            beslutter = "secret-beslutter-ung",
            saksbehandler = "secret-saksbehandler-ung",
            ansvarligEnhetKode = "7310",
        )
        val avp = AvpBehandling(
            saksnummer = "sak-log-avp",
            behandlingId = "behandling-log-avp",
            søkersAktørId = Aktør(444555666L, "Sensitive rolle AVP", "Sensitive beskrivelse AVP"),
            beslutter = "secret-beslutter-avp",
            saksbehandler = "secret-saksbehandler-avp",
            ansvarligEnhetKode = "8420",
        )

        val ungLogJson = ForvaltningSensitiveObjectMapper.prettyInstance.writeValueAsString(ung)
        val avpLogJson = ForvaltningSensitiveObjectMapper.prettyInstance.writeValueAsString(avp)

        val ungLogNode = objectMapper.readTree(ungLogJson)
        assertJsonEquals(objectMapper.writeValueAsString(ung.søkersAktørId), ungLogNode.get("søkersAktørId").toString())
        assertSensitiveFieldsHidden(
            ungLogJson,
            sensitiveValues = listOf("7310"),
        )
        assertEquals(ung.beslutter, ungLogNode.get("beslutter").asText())
        assertEquals(ung.saksbehandler, ungLogNode.get("saksbehandler").asText())
        assertSensitiveFieldsHidden(
            avpLogJson,
            sensitiveValues = listOf("8420"),
        )
        val avpLogNode = objectMapper.readTree(avpLogJson)
        assertJsonEquals(objectMapper.writeValueAsString(avp.søkersAktørId), avpLogNode.get("søkersAktørId").toString())
        assertEquals(avp.beslutter, avpLogNode.get("beslutter").asText())
        assertEquals(avp.saksbehandler, avpLogNode.get("saksbehandler").asText())
    }

    @Test
    fun `K9 continues to omit null fields`() {
        val behandling = K9Behandling(behandlingId = "behandling-k9")
        val expectedJson = """{"behandlingId":"behandling-k9","helautomatiskBehandlet":false}"""

        assertJsonEquals(expectedJson, objectMapper.writeValueAsString(behandling))
        assertJsonEquals(expectedJson, behandling.toJson())
    }

    private fun assertJsonEquals(expectedJson: String, actualJson: String) {
        assertEquals(objectMapper.readTree(expectedJson), objectMapper.readTree(actualJson))
    }

    private fun assertSensitiveFieldsHidden(
        json: String,
        sensitiveValues: List<String>,
    ) {
        assertFalse(json.contains("\"ansvarligEnhetKode\""), "Field should be hidden: ansvarligEnhetKode")
        sensitiveValues.forEach { value -> assertFalse(json.contains(value), "Value should be hidden: $value") }

        val jsonNode = objectMapper.readTree(json)
        assertTrue(jsonNode.has("saksnummer"))
        assertTrue(jsonNode.has("ytelseType"))
        assertTrue(jsonNode.has("behandlingId"))
    }
}
