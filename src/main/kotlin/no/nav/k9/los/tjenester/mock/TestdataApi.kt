package no.nav.k9.los.tjenester.mock

import io.github.smiley4.ktoropenapi.delete
import io.github.smiley4.ktoropenapi.get
import io.github.smiley4.ktoropenapi.openApi
import io.github.smiley4.ktoropenapi.post
import io.github.smiley4.ktoropenapi.route
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.*
import java.util.UUID

internal fun Route.testdataApi(
    testdataTjeneste: TestdataTjeneste,
) {
    route("/api/testdata", {
        specName = "testdata"
        tags("Testdata")
    }) {
        route("openapi.json") { openApi("testdata") }
        get("/ready", {
            operationId = "testdataKlar"
            summary = "Sjekk om testsaksbehandlerne er opprettet"
            response {
                HttpStatusCode.OK to { description = "Testdata er klare" }
                HttpStatusCode.ServiceUnavailable to { description = "Testsaksbehandlerne er ikke opprettet ennå" }
            }
        }) {
            call.respond(if (testdataTjeneste.erKlar()) HttpStatusCode.OK else HttpStatusCode.ServiceUnavailable)
        }
        post("/oppgaver", {
            operationId = "opprettTestoppgave"
            summary = "Opprett én åpen k9sak-oppgave som kan slettes igjen"
            response {
                HttpStatusCode.Created to { body<Testoppgave>() }
            }
        }) {
            call.respond(HttpStatusCode.Created, testdataTjeneste.opprettOppgave())
        }
        delete("/oppgaver/{id}", {
            operationId = "slettTestoppgave"
            summary = "Slett en testoppgave opprettet med POST /oppgaver"
            request {
                pathParameter<UUID>("id") { description = "Id-en fra opprettelsen" }
            }
            response {
                HttpStatusCode.NoContent to { description = "Oppgaven er slettet" }
                HttpStatusCode.NotFound to { description = "Oppgaven ble ikke opprettet av dette endepunktet" }
            }
        }) {
            val id = UUID.fromString(call.parameters["id"])
            val slettet = testdataTjeneste.slettOppgave(id)
            call.respond(if (slettet) HttpStatusCode.NoContent else HttpStatusCode.NotFound)
        }
        post("/generer", {
            operationId = "genererTestdata"
            summary = "Generer tilfeldige oppgaver per oppgavetype"
            request {
                body<GenererTestdataDto> { description = "Antall per type. Utelatte typer får 0." }
            }
            response {
                HttpStatusCode.NoContent to { description = "Oppgavene er generert" }
                HttpStatusCode.BadRequest to { description = "Antall utenfor 0..$MAKS_ANTALL" }
            }
        }) {
            val antall = call.receive<GenererTestdataDto>()
            if (!antall.erGyldig()) {
                call.respond(HttpStatusCode.BadRequest, "Antall må være mellom 0 og $MAKS_ANTALL per type")
                return@post
            }
            localSetup.initK9SakOppgaver(antall.k9sak)
            localSetup.initK9Klageoppgaver(antall.k9klage)
            localSetup.initK9Tilbakeoppgaver(antall.k9tilbake)
            localSetup.initK9Punsjoppgaver(antall.k9punsj)
            localSetup.initAktivitetspengeroppgaver(antall.aktivitetspenger)
            localSetup.initAktivitetspengerTilbakeoppgaver(antall.aktivitetspengerTilbake)
            localSetup.initUngoppgaver(antall.ung)
            localSetup.initUngTilbakeoppgaver(antall.ungTilbake)
            call.respond(HttpStatusCode.NoContent)
        }
    }
}

private const val MAKS_ANTALL = 1000

internal data class GenererTestdataDto(
    val k9sak: Int = 0,
    val k9klage: Int = 0,
    val k9tilbake: Int = 0,
    val k9punsj: Int = 0,
    val aktivitetspenger: Int = 0,
    val aktivitetspengerTilbake: Int = 0,
    val ung: Int = 0,
    val ungTilbake: Int = 0,
) {
    fun erGyldig() = listOf(
        k9sak, k9klage, k9tilbake, k9punsj, aktivitetspenger, aktivitetspengerTilbake, ung, ungTilbake,
    ).all { it in 0..MAKS_ANTALL }
}
