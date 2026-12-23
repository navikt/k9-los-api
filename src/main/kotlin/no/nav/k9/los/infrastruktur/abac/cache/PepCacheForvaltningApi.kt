package no.nav.k9.los.infrastruktur.abac.cache

import io.github.smiley4.ktoropenapi.delete
import io.github.smiley4.ktoropenapi.get
import io.github.smiley4.ktoropenapi.post
import io.ktor.http.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import no.nav.k9.los.infrastruktur.abac.IPepClient
import no.nav.k9.los.infrastruktur.rest.RequestContextService
import no.nav.k9.los.infrastruktur.rest.område
import org.koin.ktor.ext.inject

internal fun Route.PepCacheForvaltningApi() {
    val requestContextService by inject<RequestContextService>()
    val pepClient by inject<IPepClient>()
    val jobb by inject<PepCacheLukkedeOppgaverJobb>()
    val pepCacheService by inject<PepCacheService>()

    post("/lukkede-oppgaver/start-jobb", {
        tags("Forvaltning / Pep-cache")
        description = "Start jobb som oppdaterer PEP-cachen for lukkede oppgaver i området, eldste oppdatering først. " +
                "Bestillingen ligger i minnet og må gjøres på nytt etter omstart."
        request { body<PepCacheLukkedeOppgaverBestilling>() }
        response {
            HttpStatusCode.OK to { body<PepCacheLukkedeOppgaverStatus>() }
            HttpStatusCode.BadRequest to { description = "Ugyldige parametre" }
            HttpStatusCode.Conflict to { description = "En kjøring pågår allerede, i dette eller et annet område" }
            HttpStatusCode.Forbidden to { description = "Mangler tilgang til forvaltning i området" }
        }
    }) {
        requestContextService.withRequestContext(call) {
            if (!pepClient.kanLeggeUtDriftsmelding()) {
                call.respond(HttpStatusCode.Forbidden)
                return@withRequestContext
            }
            val bestilling = call.receive<PepCacheLukkedeOppgaverBestilling>()
            val feil = bestilling.valider()
            if (feil != null) {
                call.respond(HttpStatusCode.BadRequest, feil)
                return@withRequestContext
            }
            val status = jobb.bestill(coroutineContext.område(), bestilling)
            if (status == null) {
                val pågående = jobb.pågåendeOmråde()?.let { " i $it" }.orEmpty()
                call.respond(HttpStatusCode.Conflict, "En kjøring pågår allerede$pågående")
            } else {
                call.respond(status)
            }
        }
    }

    post("/lukkede-oppgaver/dry-run", {
        tags("Forvaltning / Pep-cache")
        description = "Antall lukkede oppgaver i området en bestilling med disse parametrene vil forsøke å oppdatere. Kaller ikke sif-abac-pdp."
        request { body<PepCacheLukkedeOppgaverBestilling>() }
        response {
            HttpStatusCode.OK to { body<PepCacheLukkedeOppgaverDryRun>() }
            HttpStatusCode.BadRequest to { description = "Ugyldige parametre" }
            HttpStatusCode.Forbidden to { description = "Mangler tilgang til forvaltning i området" }
        }
    }) {
        requestContextService.withRequestContext(call) {
            if (!pepClient.kanLeggeUtDriftsmelding()) {
                call.respond(HttpStatusCode.Forbidden)
                return@withRequestContext
            }
            val bestilling = call.receive<PepCacheLukkedeOppgaverBestilling>()
            val feil = bestilling.valider()
            if (feil != null) {
                call.respond(HttpStatusCode.BadRequest, feil)
                return@withRequestContext
            }
            call.respond(PepCacheLukkedeOppgaverDryRun(pepCacheService.tellLukkedeOppgaver(coroutineContext.område(), bestilling)))
        }
    }

    get("/lukkede-oppgaver/status", {
        tags("Forvaltning / Pep-cache")
        description = "Status for jobben som oppdaterer PEP-cachen for lukkede oppgaver i området. Bare siste bestilling på tvers av områder huskes."
        response {
            HttpStatusCode.OK to { body<PepCacheLukkedeOppgaverStatus>() }
            HttpStatusCode.NotFound to { description = "Siste bestilling gjelder ikke dette området, eller ingen bestilling siden omstart" }
            HttpStatusCode.Forbidden to { description = "Mangler tilgang til forvaltning i området" }
        }
    }) {
        requestContextService.withRequestContext(call) {
            if (!pepClient.kanLeggeUtDriftsmelding()) {
                call.respond(HttpStatusCode.Forbidden)
                return@withRequestContext
            }
            val status = jobb.status(coroutineContext.område())
            if (status == null) call.respond(HttpStatusCode.NotFound, "Siste bestilling gjelder ikke dette området, eller ingen bestilling siden omstart") else call.respond(status)
        }
    }

    delete("/lukkede-oppgaver/stopp-jobb", {
        tags("Forvaltning / Pep-cache")
        description = "Stopp pågående jobb som oppdaterer PEP-cachen for lukkede oppgaver i området"
        response {
            HttpStatusCode.OK to { body<PepCacheLukkedeOppgaverStatus>() }
            HttpStatusCode.NotFound to { description = "Siste bestilling gjelder ikke dette området, eller ingen bestilling siden omstart" }
            HttpStatusCode.Forbidden to { description = "Mangler tilgang til forvaltning i området" }
        }
    }) {
        requestContextService.withRequestContext(call) {
            if (!pepClient.kanLeggeUtDriftsmelding()) {
                call.respond(HttpStatusCode.Forbidden)
                return@withRequestContext
            }
            val status = jobb.stopp(coroutineContext.område())
            if (status == null) call.respond(HttpStatusCode.NotFound) else call.respond(status)
        }
    }
}
