package no.nav.k9.los.tjenester.mock

import com.fasterxml.jackson.databind.ObjectMapper
import io.github.smiley4.ktoropenapi.OpenApi
import io.github.smiley4.ktoropenapi.config.OpenApiPluginConfig
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.jackson.jackson
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import no.nav.k9.los.AbstractK9LosIntegrationTest
import no.nav.k9.los.k9LosOpenApiConfig
import no.nav.k9.los.domeneadaptere.eventtiloppgave.ung.UngOmrådesetup
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgavemottak.OppgaveV3Tjeneste
import no.nav.k9.los.oppgaveuthenting.query.OppgaveQueryService
import no.nav.ung.kodeverk.behandling.BehandlingType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.koin.test.get

class TestdataApiTest : AbstractK9LosIntegrationTest() {

    @BeforeEach
    fun setup() {
        get<UngOmrådesetup>().setup()
    }

    private fun ApplicationTestBuilder.oppsett() {
        application {
            install(ContentNegotiation) { jackson() }
            install(OpenApi, OpenApiPluginConfig::k9LosOpenApiConfig)
            routing {
                testdataApi(TestdataTjeneste(get(), get(), get(), get(), get(), get()))
            }
        }
    }

    @Test
    fun `testdata-endepunktene har egen OpenAPI-spesifikasjon`() = testApplication {
        oppsett()

        val spec = ObjectMapper().readTree(client.get("/api/testdata/openapi.json").bodyAsText())

        assertEquals("Los testdata-API", spec["info"]["title"].textValue())
        listOf("/api/testdata/ready", "/api/testdata/oppgaver", "/api/testdata/oppgaver/{id}", "/api/testdata/generer")
            .forEach { assertTrue(spec["paths"].has(it)) { "Mangler $it i spesifikasjonen" } }
        assertFalse(spec["paths"].has("/api/testdata/openapi.json"))
    }

    @Test
    fun `generer lager oppgaver for typene i forespørselen`() = testApplication {
        oppsett()

        val response = client.post("/api/testdata/generer") {
            contentType(ContentType.Application.Json)
            setBody("""{"ung": 5, "ungTilbake": 3}""")
        }

        assertEquals(HttpStatusCode.NoContent, response.status)
        val (antallAlle, _) = get<OppgaveV3Tjeneste>().tellAntall()
        assertTrue(antallAlle >= 8) { "Forventet minst 8 oppgaver, fant $antallAlle" }
        val antallTilbake = get<OppgaveQueryService>().tellOppgaver(
            Områder.UNGDOMSPROGRAMYTELSEN, BehandlingType.TILBAKEKREVING, BehandlingType.REVURDERING_TILBAKEKREVING,
        )
        assertEquals(3L, antallTilbake)
    }

    @Test
    fun `ugyldig antall avvises uten at noe genereres`() = testApplication {
        oppsett()
        val (før, _) = get<OppgaveV3Tjeneste>().tellAntall()

        for (body in listOf("""{"ung": 5, "ungTilbake": -1}""", """{"ung": 1001}""")) {
            val response = client.post("/api/testdata/generer") {
                contentType(ContentType.Application.Json)
                setBody(body)
            }
            assertEquals(HttpStatusCode.BadRequest, response.status)
        }

        val (etter, _) = get<OppgaveV3Tjeneste>().tellAntall()
        assertEquals(før, etter)
    }
}
