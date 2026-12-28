package no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.oppgavedefinisjon

import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.kodeverk.K9Oppgavetypenavn
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.oppgavedefinisjon.K9Felter.Behandling
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.oppgavedefinisjon.K9Felter.Sak
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.oppgavedefinisjon.K9Felter.Soknad
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.oppgavedefinisjon.K9Felter.Aksjonspunkt
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.oppgavedefinisjon.K9Felter.Saksbehandling
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.oppgavedefinisjon.K9Felter.Ventetid
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.oppgavedefinisjon.K9Felter.Klage
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.oppgavedefinisjon.K9Felter.Tilbake
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.oppgavedefinisjon.K9Felter.Punsj
import no.nav.k9.los.oppgavedefinisjon.oppgavetype.OppgavetyperDto
import no.nav.k9.los.oppgavedefinisjon.typesikker.Oppgavefeltsett
import no.nav.k9.los.oppgavedefinisjon.typesikker.Oppgavetypedefinisjon
import no.nav.k9.los.oppgavedefinisjon.typesikker.Oppgavetypekatalog
import no.nav.k9.los.oppgavemottak.feltutlederforlagring.AkkumulertVentetidAnnet
import no.nav.k9.los.oppgavemottak.feltutlederforlagring.AkkumulertVentetidAnnetIkkeSaksbehandlingstid
import no.nav.k9.los.oppgavemottak.feltutlederforlagring.AkkumulertVentetidArbeidsgiver
import no.nav.k9.los.oppgavemottak.feltutlederforlagring.AkkumulertVentetidSaksbehandler
import no.nav.k9.los.oppgavemottak.feltutlederforlagring.AkkumulertVentetidSøker
import no.nav.k9.los.oppgavemottak.feltutlederforlagring.AkkumulertVentetidTekniskFeil
import no.nav.k9.los.oppgavemottak.feltutlederforlagring.FerdigstiltEnhet
import no.nav.k9.los.oppgavemottak.feltutlederforlagring.FerdigstiltTidspunkt

object K9Oppgavetyper : Oppgavetypekatalog(K9Felter) {
    private val fellesFagsakfelter = Oppgavefeltsett {
        påkrevd(Behandling.behandlingUuid)
        påkrevd(Sak.aktorId)
        påkrevd(Sak.fagsystem, visPåOppgave = false)
        påkrevd(Sak.saksnummer)
    }

    private val fellesSakOgKlagefelter = Oppgavefeltsett {
        påkrevd(Behandling.resultattype)
        valgfri(Behandling.behandlingssteg)
        valgfri(Sak.mottattDato)
        valgfri(Sak.registrertDato)
        valgfri(Sak.vedtaksdato)
        påkrevd(Sak.ytelsestype)
        påkrevd(Behandling.behandlingsstatus)
        påkrevd(Behandling.behandlingTypekode)
        valgfri(Sak.relatertPartAktorid)
        valgfri(Saksbehandling.behandlendeEnhet)
        valgfri(Sak.pleietrengendeAktorId)
        valgfri(Saksbehandling.ansvarligSaksbehandler)
        valgfri(Saksbehandling.ansvarligBeslutter)
        valgfri(Saksbehandling.liggerHosBeslutter)
        valgfri(Saksbehandling.tidFørsteGangHosBeslutter)
        påkrevd(Sak.totrinnskontroll)
        påkrevd(Behandling.helautomatiskBehandlet, visPåOppgave = false)
        valgfri(Behandling.behandlingsårsak)
        valgfri(Sak.fagsakÅr)
    }

    private val fellesAksjonspunktfelter = Oppgavefeltsett {
        valgfri(Aksjonspunkt.aksjonspunkt)
        valgfri(Aksjonspunkt.aktivtAksjonspunkt)
        valgfri(Ventetid.aktivVenteårsak)
        valgfri(Ventetid.aktivVentefrist)
        valgfri(Aksjonspunkt.løsbartAksjonspunkt)
        valgfri(Aksjonspunkt.utførtAksjonspunkt)
        valgfri(Aksjonspunkt.avbruttAksjonspunkt)
        valgfri(Aksjonspunkt.fremtidigAksjonspunkt)
    }

    private val lagringsfelter = Oppgavefeltsett {
        valgfri(
            Sak.ferdigstiltTidspunkt,
            visPåOppgave = false,
            feltutlederForLagring = FerdigstiltTidspunkt::class,
        )
        valgfri(
            Saksbehandling.ferdigstiltEnhet,
            visPåOppgave = false,
            feltutlederForLagring = FerdigstiltEnhet::class,
        )
    }

    private val akkumulertVentetidfelter = Oppgavefeltsett {
        valgfri(
            Ventetid.akkumulertVentetidSaksbehandlerForTidligereVersjoner,
            visPåOppgave = false,
            feltutlederForLagring = AkkumulertVentetidSaksbehandler::class,
        )
        valgfri(
            Ventetid.akkumulertVentetidSøkerForTidligereVersjoner,
            visPåOppgave = false,
            feltutlederForLagring = AkkumulertVentetidSøker::class,
        )
        valgfri(
            Ventetid.akkumulertVentetidTekniskFeilForTidligereVersjoner,
            visPåOppgave = false,
            feltutlederForLagring = AkkumulertVentetidTekniskFeil::class,
        )
        valgfri(
            Ventetid.akkumulertVentetidArbeidsgiverForTidligereVersjoner,
            visPåOppgave = false,
            feltutlederForLagring = AkkumulertVentetidArbeidsgiver::class,
        )
        valgfri(
            Ventetid.akkumulertVentetidAnnetForTidligereVersjoner,
            visPåOppgave = false,
            feltutlederForLagring = AkkumulertVentetidAnnet::class,
        )
        valgfri(
            Ventetid.akkumulertVentetidAnnetIkkeSaksbehandlingstidForTidligereVersjoner,
            visPåOppgave = false,
            feltutlederForLagring = AkkumulertVentetidAnnetIkkeSaksbehandlingstid::class,
        )
    }

    private fun fagsakUrl(frontendUrl: String) = "$frontendUrl/fagsak/{${K9Felter.område.eksternId}.${Sak.saksnummer.id}}/"

    val SAK = Oppgavetypedefinisjon(K9Oppgavetypenavn.SAK.kode, ::fagsakUrl) {
        inkluder(fellesFagsakfelter)
        inkluder(fellesSakOgKlagefelter)
        inkluder(fellesAksjonspunktfelter)
        valgfri(Behandling.historisk)
        valgfri(Sak.tidSidenMottattDato)
        påkrevd(Ventetid.avventerSøker, visPåOppgave = false)
        påkrevd(Ventetid.avventerArbeidsgiver, visPåOppgave = false)
        påkrevd(Ventetid.avventerSaksbehandler, visPåOppgave = false)
        påkrevd(Ventetid.avventerTekniskFeil, visPåOppgave = false)
        påkrevd(Ventetid.avventerAnnet, visPåOppgave = false)
        påkrevd(Ventetid.avventerAnnetIkkeSaksbehandlingstid, visPåOppgave = false)
        inkluder(akkumulertVentetidfelter)
        valgfri(Ventetid.akkumulertVentetidAnnetIkkeSaksbehandlingstid)
        valgfri(Ventetid.akkumulertVentetidAnnet)
        valgfri(Ventetid.akkumulertVentetidArbeidsgiver)
        valgfri(Ventetid.akkumulertVentetidSaksbehandler)
        valgfri(Ventetid.akkumulertVentetidSøker)
        valgfri(Ventetid.akkumulertVentetidTekniskFeil)
        valgfri(Ventetid.oppgavesaksbehandlingstid)
        valgfri(Soknad.nyeKrav)
        valgfri(Soknad.bareNyeKrav)
        valgfri(Soknad.antallOmsøkteDager)
        valgfri(Soknad.fraEndringsdialog, visPåOppgave = false)
        valgfri(Soknad.hastesak, defaultverdi = false)
        påkrevd(Soknad.utenlandstilsnitt, defaultverdi = false)
        påkrevd(Soknad.direkteutbetaling, defaultverdi = false)
        valgfri(Soknad.søknadsårsak)
        valgfri(Soknad.relevanteSøknadsperioder)
        valgfri(Soknad.antallOmsøkteDagerSomErPassert)
        inkluder(lagringsfelter)
    }

    val KLAGE = Oppgavetypedefinisjon(K9Oppgavetypenavn.KLAGE.kode, ::fagsakUrl) {
        inkluder(fellesFagsakfelter)
        valgfri(Behandling.påklagdBehandlingUuid)
        valgfri(Behandling.påklagdBehandlingtype)
        inkluder(fellesSakOgKlagefelter)
        inkluder(fellesAksjonspunktfelter)
        påkrevd(Ventetid.avventerSaksbehandler)
        valgfri(Soknad.utenlandstilsnitt, defaultverdi = false)
        valgfri(Klage.oversendtKlageinstansTidspunkt, visPåOppgave = false)
        valgfri(Klage.oversendtKabalTidspunkt, visPåOppgave = false)
        inkluder(lagringsfelter)
    }

    val TILBAKE = Oppgavetypedefinisjon(K9Oppgavetypenavn.TILBAKE.kode, ::fagsakUrl) {
        inkluder(fellesFagsakfelter)
        valgfri(Tilbake.førsteFeilutbetalingDato)
        valgfri(Tilbake.feilutbetaltBeløp)
        valgfri(Sak.mottattDato)
        valgfri(Sak.registrertDato)
        påkrevd(Sak.ytelsestype)
        påkrevd(Behandling.behandlingsstatus)
        påkrevd(Behandling.behandlingTypekode)
        valgfri(Saksbehandling.behandlendeEnhet)
        valgfri(Saksbehandling.ansvarligSaksbehandler)
        valgfri(Saksbehandling.ansvarligBeslutter)
        valgfri(Saksbehandling.liggerHosBeslutter)
        valgfri(Saksbehandling.tidFørsteGangHosBeslutter)
        valgfri(Aksjonspunkt.løsbartAksjonspunkt)
        valgfri(Aksjonspunkt.utførtAksjonspunkt)
        valgfri(Aksjonspunkt.avbruttAksjonspunkt)
        valgfri(Behandling.behandlingssteg, visPåOppgave = false)
        valgfri(Behandling.resultattype, visPåOppgave = false)
        valgfri(Behandling.helautomatiskBehandlet, visPåOppgave = false)
        inkluder(lagringsfelter)
    }

    private fun punsjUrl(frontendUrl: String) = "$frontendUrl/journalpost/{${Punsj.journalpostId.id}}/"

    val PUNSJ = Oppgavetypedefinisjon(K9Oppgavetypenavn.PUNSJ.kode, ::punsjUrl) {
        valgfri(Sak.aktorId)
        valgfri(Sak.pleietrengendeAktorId)
        valgfri(Behandling.behandlingTypekode)
        valgfri(Behandling.helautomatiskBehandlet)
        valgfri(Sak.ytelsestype)
        valgfri(Saksbehandling.ansvarligSaksbehandler)
        valgfri(Punsj.journalfort)
        valgfri(Punsj.journalfortTidspunkt)
        valgfri(Punsj.journalpostId)
        påkrevd(Sak.registrertDato)
        valgfri(Sak.mottattDato)
        inkluder(lagringsfelter)
    }

    override val oppgavetyper = listOf(SAK, KLAGE, TILBAKE, PUNSJ)

    fun tilDto(k9FrontendUrl: String, k9PunsjFrontendUrl: String): OppgavetyperDto =
        katalogTilDto { oppgavetype ->
            if (oppgavetype === PUNSJ) k9PunsjFrontendUrl else k9FrontendUrl
        }
}
