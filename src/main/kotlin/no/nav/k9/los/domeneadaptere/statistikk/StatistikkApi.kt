package no.nav.k9.los.domeneadaptere.statistikk

import io.github.smiley4.ktoropenapi.get
import io.github.smiley4.ktoropenapi.put
import io.ktor.http.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.swagger.v3.oas.models.media.StringSchema
import no.nav.helse.dusseldorf.ktor.core.DefaultProblemDetails
import no.nav.helse.dusseldorf.ktor.core.Throwblem
import no.nav.k9.los.infrastruktur.abac.IPepClient
import no.nav.k9.los.infrastruktur.rest.RequestContextService
import org.koin.ktor.ext.inject
import kotlin.concurrent.thread

internal fun Route.StatistikkApi() {
    val requestContextService by inject<RequestContextService>()
    val oppgavestatistikkTjeneste by inject<OppgavestatistikkTjeneste>()
    val statistikkRepository by inject<StatistikkRepository>()
    val pepClient by inject<IPepClient>()

    put({
        tags("Forvaltning")
        summary = "Spill av usendt statistikk"
    }) {
        requestContextService.withRequestContext(call) {
            if (pepClient.kanLeggeUtDriftsmelding()) {
                thread(
                    start = true,
                    isDaemon = true,
                    name = "Oppgavestatistikksender"
                ) {
                    oppgavestatistikkTjeneste.spillAvUsendtStatistikk()
                }

                call.respond(HttpStatusCode.NoContent)
            } else {
                call.respond(HttpStatusCode.Forbidden)
            }
        }
    }


    val oppgavetyperPerKode = statistikkRepository.aktiveDvhOppgavetyper.values.flatten().associateBy { it.kode }
    val oppgavetypeSchema = StringSchema().apply { setEnum(oppgavetyperPerKode.keys.toList()) }

    get("resendStatistikkFraStart/{oppgavetype}", {
        tags("Forvaltning")
        description =
            "Nullstill statistikksending for en oppgavetype, slik at alle oppgaver av den typen blir resendt til DVH"
        request {
            pathParameter("oppgavetype", oppgavetypeSchema) {
                description = "Oppgavetype som er aktiv for statistikksending til DVH"
                required = true
            }
        }
        response {
            HttpStatusCode.BadRequest to { description = "Oppgavetypen er ikke aktiv for statistikksending til DVH" }
        }
    }) {
        requestContextService.withRequestContext(call) {
            if (pepClient.kanLeggeUtDriftsmelding()) {
                val oppgavetype = oppgavetyperPerKode[call.parameters["oppgavetype"]]
                    ?: throw Throwblem(
                        DefaultProblemDetails(
                            title = "ugyldig-oppgavetype",
                            status = HttpStatusCode.BadRequest.value,
                            detail = "Velg en oppgavetype som er aktiv for statistikksending til DVH.",
                        )
                    )
                oppgavestatistikkTjeneste.slettStatistikkgrunnlag(oppgavetype)
                call.respond(HttpStatusCode.NoContent)
            } else {
                call.respond(HttpStatusCode.Forbidden)
            }
        }
    }
}