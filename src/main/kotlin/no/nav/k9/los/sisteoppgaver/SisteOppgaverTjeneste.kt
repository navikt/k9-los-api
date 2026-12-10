package no.nav.k9.los.sisteoppgaver

import io.opentelemetry.api.trace.Span
import io.opentelemetry.extension.kotlin.asContextElement
import kotlinx.coroutines.*
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.kodeverk.AvpOppgavetypenavn
import no.nav.k9.los.domeneadaptere.eventtiloppgave.ung.kodeverk.UngOppgavetypenavn
import no.nav.k9.los.infrastruktur.abac.IPepClient
import no.nav.k9.los.infrastruktur.db.TransactionalManager
import no.nav.k9.los.infrastruktur.idtoken.IIdToken
import no.nav.k9.los.infrastruktur.pdl.IPdlService
import no.nav.k9.los.infrastruktur.pdl.fnr
import no.nav.k9.los.infrastruktur.pdl.navn
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgaveuthenting.OppgaveNøkkelDto
import no.nav.k9.los.oppgaveuthenting.OppgaveRepository
import org.slf4j.LoggerFactory
import kotlin.time.Duration.Companion.seconds

class SisteOppgaverTjeneste(
    private val sisteOppgaverRepository: SisteOppgaverRepository,
    private val oppgaveRepository: OppgaveRepository,
    private val pepClient: IPepClient,
    private val pdlService: IPdlService,
    private val transactionalManager: TransactionalManager
) {
    private val log = LoggerFactory.getLogger(SisteOppgaverTjeneste::class.java)

    suspend fun hentSisteOppgaver(område: Områder, idToken: IIdToken): List<SisteOppgaverDto> {
        return try {
            val oppgaver =
                transactionalManager.transaction { tx ->
                    val sisteOppgaveIds = sisteOppgaverRepository.hentSisteOppgaver(område, idToken.getNavIdent(), tx)
                    sisteOppgaveIds.map { eksternOppgaveId ->
                        oppgaveRepository.hentNyesteOppgaveForEksternId(
                            tx,
                            eksternOppgaveId.område,
                            eksternOppgaveId.eksternId
                        )
                    }
                }

            if (oppgaver.isEmpty()) return emptyList()

            val innhentinger = try {
                withContext(Dispatchers.IO + Span.current().asContextElement()) {
                    oppgaver.map { oppgave ->
                        async {
                            try {
                                val harTilgang = pepClient.harTilgangTilOppgaveV3(område, idToken, oppgave)
                                val personPdl = oppgave.hentVerdi("aktorId")?.let {
                                    pdlService.person(it)
                                }
                                Triple(harTilgang, personPdl, oppgave)
                            } catch (e: Exception) {
                                log.info("Feil ved pep- og pdl-kall av oppgave ${oppgave.eksternId}", e)
                                Triple(false, null, oppgave)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                log.warn("Feil ved parallell innhenting av tilgangs- og persondata", e)
                throw e
            }

            try {
                withTimeout(5.seconds) { innhentinger.awaitAll() }
                    .filter { (harTilgang) -> harTilgang }
                    .map { (_, personPdl, oppgave) ->
                        val navnOgFnr = personPdl?.person?.let { "${it.navn()} ${it.fnr()}" } ?: "Ukjent"
                        val oppgavetypeTittel = when (oppgave.oppgavetype.eksternId) {
                            "k9sak" -> "K9"
                            "k9punsj" -> "Punsj"
                            "k9tilbake" -> "Tilbake"
                            "k9klage" -> "Klage"
                            AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL1.kode, AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL2.kode -> ""
                            AvpOppgavetypenavn.AKTIVITETSPENGERKLAGE.kode -> AvpOppgavetypenavn.AKTIVITETSPENGERKLAGE.navn
                            AvpOppgavetypenavn.AKTIVITETSPENGERTILBAKE.kode -> AvpOppgavetypenavn.AKTIVITETSPENGERTILBAKE.navn
                            UngOppgavetypenavn.UNGDOMSPROGRAMYTELSENORDINÆR.kode -> UngOppgavetypenavn.UNGDOMSPROGRAMYTELSENORDINÆR.navn
                            UngOppgavetypenavn.UNGDOMSPROGRAMYTELSENKLAGE.kode -> UngOppgavetypenavn.UNGDOMSPROGRAMYTELSENKLAGE.navn
                            UngOppgavetypenavn.UNGDOMSPROGRAMYTELSENTILBAKE.kode -> UngOppgavetypenavn.UNGDOMSPROGRAMYTELSENTILBAKE.navn
                            else -> oppgave.oppgavetype.eksternId
                        }.let { if (it.isNotEmpty()) " ($it)" else "" }
                        SisteOppgaverDto(
                            oppgaveEksternId = oppgave.eksternId,
                            tittel = "$navnOgFnr$oppgavetypeTittel",
                            url = oppgave.getOppgaveBehandlingsurl(),
                        )
                    }
            } catch (e: TimeoutCancellationException) {
                log.warn("Timeout ved henting av siste oppgaver - operasjonen tok lengre enn 5 sekunder", e)
                throw e
            }
        } catch (e: Exception) {
            log.warn("Uventet feil ved henting av siste oppgaver", e)
            throw e
        }
    }

    fun lagreSisteOppgave(
        område: Områder, idToken: IIdToken, oppgaveNøkkelDto: OppgaveNøkkelDto
    ) {
        val brukerIdent = idToken.getNavIdent()
        transactionalManager.transaction { tx ->
            sisteOppgaverRepository.lagreSisteOppgave(
                område,
                brukerIdent,
                oppgaveNøkkelDto,
                tx
            )
            sisteOppgaverRepository.ryddOppForBrukerIdent(område, brukerIdent, tx)
        }
    }
}