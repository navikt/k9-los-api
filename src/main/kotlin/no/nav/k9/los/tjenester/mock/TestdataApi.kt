package no.nav.k9.los.tjenester.mock

import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.*
import java.util.UUID

internal fun Route.testdataApi(
    testdataTjeneste: TestdataTjeneste,
) {
    route("/api/testdata") {
        get("/ready") {
            call.respond(if (testdataTjeneste.erKlar()) HttpStatusCode.OK else HttpStatusCode.ServiceUnavailable)
        }
        post("/oppgaver") {
            call.respond(HttpStatusCode.Created, testdataTjeneste.opprettOppgave())
        }
        delete("/oppgaver/{id}") {
            val id = UUID.fromString(call.parameters["id"])
            val slettet = testdataTjeneste.slettOppgave(id)
            call.respond(if (slettet) HttpStatusCode.NoContent else HttpStatusCode.NotFound)
        }
        post("/generer") {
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
