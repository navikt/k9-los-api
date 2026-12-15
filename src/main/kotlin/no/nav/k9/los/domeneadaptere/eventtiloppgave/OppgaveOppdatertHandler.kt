package no.nav.k9.los.domeneadaptere.eventtiloppgave

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotliquery.TransactionalSession
import no.nav.k9.kodeverk.behandling.aksjonspunkt.AksjonspunktDefinisjon
import no.nav.k9.los.domeneadaptere.eventlager.EventLagret
import no.nav.k9.los.domeneadaptere.eventmottak.EventHendelse
import no.nav.k9.los.domeneadaptere.eventmottak.k9.tilbakekrav.AksjonspunktDefinisjonK9Tilbake
import no.nav.k9.los.infrastruktur.abac.cache.PepCacheInput
import no.nav.k9.los.infrastruktur.abac.cache.PepCacheService
import no.nav.k9.los.infrastruktur.utils.IkkeImplementertException
import no.nav.k9.los.ko.KøpåvirkendeHendelse
import no.nav.k9.los.ko.OppgaveHendelseMottatt
import no.nav.k9.los.kodeverk.AksjonspunktStatus
import no.nav.k9.los.kodeverk.BehandlingStatus
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgavemottak.OppgaveV3
import no.nav.k9.los.oppgaveuthenting.OppgaveRepository
import no.nav.k9.los.oppgaveuthenting.query.db.EksternOppgaveId
import no.nav.k9.los.reservasjon.ReservasjonV3Tjeneste
import org.slf4j.Logger
import org.slf4j.LoggerFactory

class OppgaveOppdatertHandler(
    private val oppgaveRepository: OppgaveRepository,
    private val reservasjonV3Tjeneste: ReservasjonV3Tjeneste,
    private val pepCacheService: PepCacheService,
    private val køpåvirkendeHendelseChannel: Channel<KøpåvirkendeHendelse>,
) {
    private val log: Logger = LoggerFactory.getLogger(OppgaveOppdatertHandler::class.java)

    internal fun oppdaterPepCache(oppgave: OppgaveV3, tx: TransactionalSession) {
        runBlocking(Dispatchers.IO) {
            pepCacheService.oppdater(
                tx,
                PepCacheInput(
                    oppgave.eksternId,
                    oppgave.hentVerdi("saksnummer"),
                    listOfNotNull(
                        oppgave.hentVerdi("aktorId"),
                        oppgave.hentVerdi("pleietrengendeAktorId"),
                        oppgave.hentVerdi("relatertPartAktorid"),
                    ),
                    oppgave.område,
                )
            )
        }
    }

    internal fun håndterOppgaveOppdatert(
        eventLagret: EventLagret,
        oppgave: OppgaveV3,
        tx: TransactionalSession,
    ) {
        runBlocking {
            køpåvirkendeHendelseChannel.send(
                OppgaveHendelseMottatt(
                    eventLagret.fagsystem,
                    EksternOppgaveId(oppgave.område, oppgave.eksternId)
                )
            )
        }

        when (eventLagret) {
            is EventLagret.K9Sak    -> håndterSakOppdatert(eventLagret, oppgave, tx)
            is EventLagret.K9Tilbake -> håndterTilbakeOppdatert(eventLagret, oppgave, tx)
            is EventLagret.K9Klage  -> håndterKlageOppdatert(eventLagret, oppgave, tx)
            is EventLagret.K9Punsj  -> håndterPunsjOppdatert(oppgave, tx)
            is EventLagret.UngSak   -> håndterUngsakOppdatert(eventLagret, oppgave, tx)
            is EventLagret.UngTilbake -> if (oppgave.status == Oppgavestatus.LUKKET || oppgave.status == Oppgavestatus.VENTER) {
                annullerReservasjonerHvisAlleOppgaverPåVentEllerAvsluttet(eventLagret, oppgave, tx)
            }
            else                     -> throw IkkeImplementertException("Håndtering av eventLagret=${eventLagret::class.simpleName} er ikke implementert")
        }
    }

    private fun håndterUngsakOppdatert(
        eventLagret: EventLagret.UngSak,
        oppgave: OppgaveV3,
        tx: TransactionalSession
    ) {
        if (oppgave.status == Oppgavestatus.LUKKET || oppgave.status == Oppgavestatus.VENTER) {
            val reservasjonsnøkler = listOf(
                eventLagret.utledReservasjonsnøkkel(erTilBeslutter = false),
                eventLagret.utledReservasjonsnøkkel(erTilBeslutter = true),
            )
            reservasjonsnøkler.forEach { reservasjonsnøkkel ->
                reservasjonV3Tjeneste.annullerReservasjonHvisFinnes(
                    oppgave.område,
                    reservasjonsnøkkel,
                    "Maskinelt annullert reservasjon, siden oppgave på reservasjonen er avsluttet eller på vent",
                    null,
                    tx
                )
            }
        }
    }

    private fun håndterPunsjOppdatert(
        oppgave: OppgaveV3,
        tx: TransactionalSession
    ) {
        if (oppgave.status == Oppgavestatus.LUKKET || oppgave.status == Oppgavestatus.VENTER) {
            reservasjonV3Tjeneste.annullerReservasjonHvisFinnes(
                oppgave.område,
                oppgave.reservasjonsnøkkel,
                "Maskinelt annullert reservasjon, siden oppgave på reservasjonen er avsluttet eller på vent",
                null,
                tx
            )
        }
    }

    private fun håndterKlageOppdatert(eventLagret: EventLagret.K9Klage, oppgave: OppgaveV3, tx: TransactionalSession) {
        val event = eventLagret.eventDto
        val erPåVent = event.aksjonspunkttilstander.any {
            it.status.erÅpentAksjonspunkt()
                    && no.nav.k9.klage.kodeverk.behandling.aksjonspunkt.AksjonspunktDefinisjon.fraKode(it.aksjonspunktKode)
                .erAutopunkt()
        }
        if (erPåVent || BehandlingStatus.AVSLUTTET.kode == event.behandlingStatus || oppgave.status == Oppgavestatus.LUKKET) {
            annullerReservasjonerHvisAlleOppgaverPåVentEllerAvsluttet(eventLagret, oppgave, tx)
        }
    }

    private fun håndterTilbakeOppdatert(
        eventLagret: EventLagret.K9Tilbake,
        oppgave: OppgaveV3,
        tx: TransactionalSession
    ) {
        val event = eventLagret.eventDto
        val erPåVent = event.aksjonspunktKoderMedStatusListe.any {
            it.value == AksjonspunktStatus.OPPRETTET.kode && AksjonspunktDefinisjonK9Tilbake.fraKode(it.key).erAutopunkt
        }
        if (erPåVent || BehandlingStatus.AVSLUTTET.kode == event.behandlingStatus || oppgave.status == Oppgavestatus.LUKKET) {
            annullerReservasjonerHvisAlleOppgaverPåVentEllerAvsluttet(eventLagret, oppgave, tx)
        }
    }

    private fun håndterSakOppdatert(eventLagret: EventLagret.K9Sak, oppgave: OppgaveV3, tx: TransactionalSession) {
        val event = eventLagret.eventDto
        val erPåVent = event.aksjonspunktTilstander.any {
            it.status.erÅpentAksjonspunkt() && AksjonspunktDefinisjon.fraKode(it.aksjonspunktKode)
                .erAutopunkt()
        }
        if (erPåVent || BehandlingStatus.AVSLUTTET.kode == event.behandlingStatus || oppgave.status == Oppgavestatus.LUKKET) {
            annullerReservasjonerHvisAlleOppgaverPåVentEllerAvsluttet(eventLagret, oppgave, tx)
        }
    }

    private fun annullerReservasjonerHvisAlleOppgaverPåVentEllerAvsluttet(
        event: EventLagret.K9Sak,
        oppgave: OppgaveV3,
        tx: TransactionalSession
    ) = annullerReservasjonerHvisAlleOppgaverPåVentEllerAvsluttet(
        event,
        oppgave,
        tx,
        beholdSaksbehandlerreservasjon = event.eventDto.eventHendelse == EventHendelse.BEHOLD_SAKSBEHANDLERS_RESERVASJON,
    )

    private fun annullerReservasjonerHvisAlleOppgaverPåVentEllerAvsluttet(
        event: EventLagret,
        oppgave: OppgaveV3,
        tx: TransactionalSession,
        beholdSaksbehandlerreservasjon: Boolean = false,
    ) {
        val saksbehandlerNøkkel = event.utledReservasjonsnøkkel(erTilBeslutter = false)
        val beslutterNøkkel = event.utledReservasjonsnøkkel(erTilBeslutter = true)
        val nøklerTilOppgavesjekk = listOf(saksbehandlerNøkkel, beslutterNøkkel)
        val nøklerTilAnnullering = if (beholdSaksbehandlerreservasjon) listOf(beslutterNøkkel) else nøklerTilOppgavesjekk
        val antallAnnullert = annullerReservasjonHvisAlleOppgaverPåVentEllerAvsluttet(
            oppgave.område, nøklerTilOppgavesjekk, nøklerTilAnnullering, tx
        )
        if (antallAnnullert > 0) {
            log.info("Annullerte $antallAnnullert reservasjoner maskinelt på oppgave ${oppgave.hentVerdi("saksnummer")} som følge av status på innkommende event")
        } else {
            log.info("Annullerte ingen reservasjoner på oppgave ${oppgave.hentVerdi("saksnummer")} som følge av status på innkommende event")
        }
    }

    private fun annullerReservasjonHvisAlleOppgaverPåVentEllerAvsluttet(
        område: Områder,
        nøklerTilOppgavesjekk: List<String>,
        nøklerTilAnnullering: List<String>,
        tx: TransactionalSession
    ): Int {
        //TODO:
        //hent reservasjon for nøkler
        //hvis opprettet dato for reservasjon er før eventLagret.eventTid
        //  -- utfør resten av denne funksjonen for den aktuelle reservasjonen
        //hvis ikke
        //  -- return
        val åpneOppgaverForReservasjonsnøkkel =
            oppgaveRepository.hentAlleÅpneOppgaverForReservasjonsnøkkel(tx, nøklerTilOppgavesjekk)
                .filter { it.status == Oppgavestatus.AAPEN }

        if (åpneOppgaverForReservasjonsnøkkel.isEmpty()) {
            return nøklerTilAnnullering.map { reservasjonsnøkkel ->
                reservasjonV3Tjeneste.annullerReservasjonHvisFinnes(
                    område,
                    reservasjonsnøkkel,
                    "Maskinelt annullert reservasjon, siden alle oppgaver på reservasjonen står på vent eller er avsluttet",
                    null,
                    tx
                )
            }.count { it }
        }
        log.info("Oppgave annulleres ikke fordi det finnes andre åpne oppgaver: [${åpneOppgaverForReservasjonsnøkkel.map { it.eksternId }}]")
        return 0
    }
}