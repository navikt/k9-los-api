package no.nav.k9.los

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import io.github.smiley4.ktoropenapi.OpenApi
import io.github.smiley4.ktoropenapi.get
import io.github.smiley4.ktoropenapi.openApi
import io.github.smiley4.ktoropenapi.route
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodeURLPathPart
import io.ktor.server.application.install
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respondText
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.helse.dusseldorf.ktor.core.DefaultStatusPages
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.kodeverk.AvpOppgavetypenavn
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.kodeverk.K9Oppgavetypenavn
import no.nav.k9.los.domeneadaptere.eventtiloppgave.ung.kodeverk.UngOppgavetypenavn
import no.nav.k9.los.domeneadaptere.statistikk.OppgavestatistikkTjeneste
import no.nav.k9.los.domeneadaptere.statistikk.StatistikkApi
import no.nav.k9.los.infrastruktur.abac.IPepClient
import no.nav.k9.los.infrastruktur.rest.OmrådeUrlSegment
import no.nav.k9.los.infrastruktur.rest.RequestContextService
import no.nav.k9.los.infrastruktur.rest.områdeApi
import no.nav.k9.los.oppgavedefinisjon.oppgavetype.OppgavetypeRepository
import org.junit.jupiter.api.Test
import org.koin.dsl.module
import org.koin.ktor.plugin.KoinIsolated
import javax.sql.DataSource
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OpenApiSpecificationTest {

    private val objectMapper = ObjectMapper()

    @Test
    fun `frontend og forvaltning eksponeres i separate spesifikasjoner`() = testApplication {
        application {
            install(OpenApi, io.github.smiley4.ktoropenapi.config.OpenApiPluginConfig::k9LosOpenApiConfig)
            routing {
                route("legacy", {
                    specName = "forvaltning"
                    operationId = "legacyOperasjon"
                }) {
                    get { call.respondText("legacy") }
                }
                route("api/fleromrade", {
                    specName = "frontend"
                    protected = true
                    request {
                        pathParameter<OmrådeUrlSegment>("omrade")
                    }
                }) {
                    områdeApi {
                        get("ressurs", {
                            operationId = "frontendOperasjon"
                        }) {
                            call.respondText("wip")
                        }
                    }
                }
                route("legacy-openapi.json") { openApi("forvaltning") }
                route("frontend-openapi.json") { openApi("frontend") }
            }
        }

        val legacy: JsonNode = objectMapper.readTree(client.get("/legacy-openapi.json").bodyAsText())
        val frontend: JsonNode = objectMapper.readTree(client.get("/frontend-openapi.json").bodyAsText())

        assertTrue(legacy["paths"].has("/legacy"))
        assertFalse(legacy["paths"].has("/api/fleromrade/{omrade}/ressurs"))
        assertEquals("legacyOperasjon", legacy.operation("/legacy")["operationId"].textValue())

        assertFalse(frontend["paths"].has("/legacy"))
        val frontendOperation = frontend.operation("/api/fleromrade/{omrade}/ressurs")
        assertEquals("frontendOperasjon", frontendOperation["operationId"].textValue())
        val områdeSchema = frontend.resolveSchema(frontendOperation.parameter("omrade")["schema"])
        assertEquals(listOf("k9", "akt", "ung"), områdeSchema["enum"].map(JsonNode::textValue))
        assertEquals(200, client.get("/api/fleromrade/ung/ressurs").status.value)
        assertEquals(404, client.get("/api/fleromrade/upy/ressurs").status.value)
    }

    @Test
    fun `resend statistikk viser og godtar DVH-oppgavetyper fra alle områder i produksjon`() = testApplication {
        val avp = AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL1
        val ung = UngOppgavetypenavn.UNGDOMSPROGRAMYTELSENORDINÆR
        val k9 = K9Oppgavetypenavn.SAK
        val avpKlage = AvpOppgavetypenavn.AKTIVITETSPENGERKLAGE
        val config = mockk<Configuration>()
        every { config.koinProfile } returns KoinProfile.PROD
        val tjeneste = mockk<OppgavestatistikkTjeneste>()
        val oppgavetyper = listOf(k9, avp, ung)
        oppgavetyper.forEach { every { tjeneste.slettStatistikkgrunnlag(it) } returns Unit }
        val pepClient = mockk<IPepClient>()
        coEvery { pepClient.kanLeggeUtDriftsmelding() } returns true

        application {
            install(KoinIsolated) {
                modules(common(this@application, config), module {
                    single<DataSource> { mockk() }
                    single<OppgavetypeRepository> { mockk() }
                    single { tjeneste }
                    single { pepClient }
                    single { RequestContextService(KoinProfile.LOCAL) }
                })
            }
            install(StatusPages) { DefaultStatusPages() }
            install(OpenApi, io.github.smiley4.ktoropenapi.config.OpenApiPluginConfig::k9LosOpenApiConfig)
            routing {
                route("statistikk", { specName = "forvaltning" }) { StatistikkApi() }
                route("openapi.json") { openApi("forvaltning") }
            }
        }

        val sti = "/statistikk/resendStatistikkFraStart"
        val spec = objectMapper.readTree(client.get("/openapi.json").bodyAsText())
        val parameter = spec.operation("$sti/{oppgavetype}").parameter("oppgavetype")
        val schema = spec.resolveSchema(parameter["schema"])
        assertTrue(parameter["required"].booleanValue())
        assertEquals("string", schema["type"].textValue())
        assertEquals(
            setOf(
                k9.kode,
                K9Oppgavetypenavn.KLAGE.kode,
                avp.kode,
                AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL2.kode,
                AvpOppgavetypenavn.AKTIVITETSPENGERTILBAKE.kode,
                ung.kode,
                UngOppgavetypenavn.UNGDOMSPROGRAMYTELSENKLAGE.kode,
                UngOppgavetypenavn.UNGDOMSPROGRAMYTELSENTILBAKE.kode,
            ),
            schema["enum"].map(JsonNode::textValue).toSet(),
        )

        for (oppgavetype in oppgavetyper) {
            assertEquals(HttpStatusCode.NoContent, client.get("$sti/${oppgavetype.kode.encodeURLPathPart()}").status)
        }
        assertEquals(HttpStatusCode.BadRequest, client.get("$sti/${avpKlage.kode}").status)
        assertEquals(HttpStatusCode.BadRequest, client.get("$sti/ukjent").status)
        coEvery { pepClient.kanLeggeUtDriftsmelding() } returns false
        assertEquals(HttpStatusCode.Forbidden, client.get("$sti/${avp.kode.encodeURLPathPart()}").status)
        verify(exactly = oppgavetyper.size) { tjeneste.slettStatistikkgrunnlag(any()) }
    }

    private fun JsonNode.operation(path: String): JsonNode {
        val pathItem = this["paths"][path]
        return pathItem.properties().first { it.key in HTTP_METHODS }.value
    }

    private fun JsonNode.parameter(name: String): JsonNode =
        this["parameters"].first { it["name"].textValue() == name }

    private fun JsonNode.resolveSchema(schema: JsonNode): JsonNode {
        val reference = schema["\$ref"]?.textValue() ?: return schema
        return reference.removePrefix("#/").split("/").fold(this) { node, segment -> node[segment] }
    }

    private companion object {
        val HTTP_METHODS = setOf("get", "post", "put", "patch", "delete", "options", "head")
    }
}
