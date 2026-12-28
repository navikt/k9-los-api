package no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.oppgavedefinisjon

import no.nav.k9.los.oppgavedefinisjon.feltdefinisjon.Synlighet.INTERNT
import no.nav.k9.los.oppgavedefinisjon.feltdefinisjon.Synlighet.OVER_STREKEN
import no.nav.k9.los.oppgavedefinisjon.feltdefinisjon.Synlighet.UNDER_STREKEN
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgavedefinisjon.typesikker.Feltgruppe
import no.nav.k9.los.oppgavedefinisjon.typesikker.Feltkatalog
import no.nav.k9.los.oppgaveuthenting.query.mapping.transientfeltutleder.K9SakAntallOmsøkteDagerSomErPassertUtleder
import no.nav.k9.los.oppgaveuthenting.query.mapping.transientfeltutleder.K9SakOppgavesaksbehandlingstidUtleder
import no.nav.k9.los.oppgaveuthenting.query.mapping.transientfeltutleder.K9SakTidSidenMottattDatoUtleder
import no.nav.k9.los.oppgaveuthenting.query.mapping.transientfeltutleder.K9SakVentetPåAnnetIkkeSaksbehandlingstidUtleder
import no.nav.k9.los.oppgaveuthenting.query.mapping.transientfeltutleder.K9SakVentetPåAnnetUtleder
import no.nav.k9.los.oppgaveuthenting.query.mapping.transientfeltutleder.K9SakVentetPåArbeidsgiverUtleder
import no.nav.k9.los.oppgaveuthenting.query.mapping.transientfeltutleder.K9SakVentetPåSaksbehandlerUtleder
import no.nav.k9.los.oppgaveuthenting.query.mapping.transientfeltutleder.K9SakVentetPåSøkerUtleder
import no.nav.k9.los.oppgaveuthenting.query.mapping.transientfeltutleder.K9SakVentetPåTekniskFeilUtleder

object K9Felter : Feltkatalog(Områder.K9) {
    override val grupper get() = listOf(Behandling, Sak, Soknad, Aksjonspunkt, Saksbehandling, Ventetid, Klage, Tilbake, Punsj)

    object Behandling : Feltgruppe() {
        val behandlingUuid = string("behandlingUuid", "Behandling", INTERNT)
        val historisk = boolean("historisk", "Historisk behandling (skjult)", INTERNT)
        val påklagdBehandlingUuid = string("påklagdBehandlingUuid", "Påklaget behandling", INTERNT)
        val påklagdBehandlingtype = string("påklagdBehandlingtype", "Påklaget behandlingtype", UNDER_STREKEN)
        val resultattype = string("resultattype", "Resultattype", UNDER_STREKEN, kodeverkId = "Resultattype")
        val behandlingssteg = string("behandlingssteg", "Behandlingssteg", UNDER_STREKEN, kodeverkId = "Behandlingssteg")
        val behandlingsstatus = string("behandlingsstatus", "Behandlingsstatus", UNDER_STREKEN, kodeverkId = "Behandlingsstatus")
        val behandlingTypekode = string("behandlingTypekode", "Behandlingstype", OVER_STREKEN, kodeverkId = "Behandlingtype")
        val behandlingsårsak = stringliste(
            "behandlingsårsak", "Behandlingsårsak", OVER_STREKEN, kodeverkId = "behandlingsårsak",
        )
        val helautomatiskBehandlet = boolean("helautomatiskBehandlet", "Helautomatisk behandlet", UNDER_STREKEN)
    }

    object Sak : Feltgruppe() {
        val aktorId = string("aktorId", "Søkers aktør-ID", INTERNT)
        val relatertPartAktorid = string("relatertPartAktorid", "Relatert part aktør-ID", INTERNT)
        val pleietrengendeAktorId = string("pleietrengendeAktorId", "Pleietrengende aktør-ID", INTERNT)
        val fagsystem = string("fagsystem", "Fagsystem", UNDER_STREKEN, kodeverkId = "Fagsystem")
        val saksnummer = string("saksnummer", "Saksnummer", UNDER_STREKEN)
        val fagsakÅr = integer("fagsakÅr", "Fagsak år", INTERNT)
        val ytelsestype = string("ytelsestype", "Ytelsestype", OVER_STREKEN, kodeverkId = "Ytelsetype")
        val mottattDato = timestamp("mottattDato", "Mottatt dato", UNDER_STREKEN, trunkerTilMikrosekunder = false)
        val tidSidenMottattDato = duration(
            "tidSidenMottattDato", "Dager siden mottatt dato", OVER_STREKEN,
            transientFeltutleder = K9SakTidSidenMottattDatoUtleder::class,
        )
        val registrertDato = timestamp("registrertDato", "Registrert dato", UNDER_STREKEN, trunkerTilMikrosekunder = false)
        val vedtaksdato = dato("vedtaksdato", "Vedtaksdato", UNDER_STREKEN)
        val totrinnskontroll = boolean("totrinnskontroll", "Må gjennom totrinnskontroll", UNDER_STREKEN)
        val ferdigstiltTidspunkt = timestamp("ferdigstiltTidspunkt", "Ferdigstilt tidspunkt", INTERNT, trunkerTilMikrosekunder = false)
    }

    object Soknad : Feltgruppe() {
        val nyeKrav = boolean("nyeKrav", "Søknad inneholder nye perioder", OVER_STREKEN)
        val bareNyeKrav = boolean("bareNyeKrav", "Søknad inneholder bare nye perioder", OVER_STREKEN)
        val antallOmsøkteDager = long("antallOmsøkteDager", "Antall dager man har søkt om støtte for", OVER_STREKEN)
        val fraEndringsdialog = boolean("fraEndringsdialog", "Oppdatert gjennom endringsdialog", OVER_STREKEN)
        val hastesak = boolean("hastesak", "Hastesak", OVER_STREKEN)
        val utenlandstilsnitt = boolean("utenlandstilsnitt", "Utenlandssak", OVER_STREKEN)
        val direkteutbetaling = boolean("direkteutbetaling", "Direkteutbetaling til søker", OVER_STREKEN)
        val søknadsårsak = stringliste(
            "søknadsårsak", "Søknadsårsak - gjelder kun omsorgspenger", OVER_STREKEN, kodeverkId = "søknadsårsak",
        )
        val relevanteSøknadsperioder = periodeliste(
            "relevanteSøknadsperioder", "Relevante søknadsperioder", UNDER_STREKEN,
            beskrivelse = "Liste over søknadsperioder i ISO 8601 intervallformat (YYYY-MM-DD/YYYY-MM-DD)",
        )
        val antallOmsøkteDagerSomErPassert = integer(
            "antallOmsøkteDagerSomErPassert", "Antall omsøkte dager som er passert", OVER_STREKEN,
            beskrivelse = "Antall dager fra relevante søknadsperioder som er før dagens dato",
            transientFeltutleder = K9SakAntallOmsøkteDagerSomErPassertUtleder::class,
        )
    }

    object Aksjonspunkt : Feltgruppe() {
        val aksjonspunkt = stringliste(
            "aksjonspunkt", "Løsbare, fremtidige og tidligere aksjonspunkt", UNDER_STREKEN,
            beskrivelse = "Løsbare- (se aksjonspunkt som kan løses), fremtidige- (se Løsbare og fremtidige aksjonspunkt) og løste aksjonspunkt",
            kodeverkId = "Aksjonspunkt",
        )
        val aktivtAksjonspunkt = stringliste(
            "aktivtAksjonspunkt", "Løsbare og fremtidige aksjonspunkt", UNDER_STREKEN,
            beskrivelse = "Løsbare aksjonspunkt (se aksjonspunkt som kan løses) og åpne aksjonspunkter som kan løses først når behandlingen når riktig steg",
            kodeverkId = "Aksjonspunkt",
        )
        val løsbartAksjonspunkt = string(
            "løsbartAksjonspunkt", "Aksjonspunkt: løsbart", OVER_STREKEN,
            beskrivelse = "Åpne aksjonspunkt som er løsbart akkurat nå, fordi de hører til steget behandlingen står i",
            kodeverkId = "Aksjonspunkt",
        )
        val utførtAksjonspunkt = stringliste(
            "utførtAksjonspunkt", "Aksjonspunkt: utførte", UNDER_STREKEN,
            beskrivelse = "Aksjonspunkter som er utført", kodeverkId = "Aksjonspunkt",
        )
        val avbruttAksjonspunkt = stringliste(
            "avbruttAksjonspunkt", "Aksjonspunkt: avbrutte", UNDER_STREKEN,
            beskrivelse = "Aksjonspunkter som er avbrutt", kodeverkId = "Aksjonspunkt",
        )
        val fremtidigAksjonspunkt = stringliste(
            "fremtidigAksjonspunkt", "Aksjonspunkt: fremtidige", UNDER_STREKEN,
            beskrivelse = "Åpne aksjonspunkter som ikke kan løses i steget behandlingen står i nå",
            kodeverkId = "Aksjonspunkt",
        )
    }

    object Saksbehandling : Feltgruppe() {
        val ansvarligSaksbehandler = string("ansvarligSaksbehandler", "Ansvarlig saksbehandler", UNDER_STREKEN)
        val ansvarligBeslutter = string("ansvarligBeslutter", "Ansvarlig beslutter", UNDER_STREKEN)
        val behandlendeEnhet = string("behandlendeEnhet", "Behandlende enhet", UNDER_STREKEN, kodeverkId = "behandlendeEnhet")
        val liggerHosBeslutter = boolean("liggerHosBeslutter", "Til beslutter", OVER_STREKEN)
        val tidFørsteGangHosBeslutter = timestamptekst(
            "tidFørsteGangHosBeslutter", "Tidspunkt oppgaven gikk til beslutter første gang", OVER_STREKEN,
        )
        val ferdigstiltEnhet = string("ferdigstiltEnhet", "Ferdigstilt av enhet", UNDER_STREKEN, kodeverkId = "behandlendeEnhet")
    }

    object Ventetid : Feltgruppe() {
        val aktivVenteårsak = string("aktivVenteårsak", "Aktiv venteårsak", UNDER_STREKEN, kodeverkId = "Venteårsak")
        val aktivVentefrist = timestamptekst("aktivVentefrist", "Aktiv ventefrist", UNDER_STREKEN)
        val avventerSaksbehandler = boolean("avventerSaksbehandler", "Avventer saksbehandler", UNDER_STREKEN)
        val avventerSøker = boolean("avventerSøker", "Avventer søker", UNDER_STREKEN)
        val avventerArbeidsgiver = boolean("avventerArbeidsgiver", "Avventer arbeidsgiver", UNDER_STREKEN)
        val avventerTekniskFeil = boolean("avventerTekniskFeil", "Avventer teknisk feil", UNDER_STREKEN)
        val avventerAnnet = boolean("avventerAnnet", "Avventer annet", UNDER_STREKEN)
        val avventerAnnetIkkeSaksbehandlingstid = boolean(
            "avventerAnnetIkkeSaksbehandlingstid", "Avventer annet (ikke saksbehandlingstid)", UNDER_STREKEN,
        )
        val akkumulertVentetidSaksbehandlerForTidligereVersjoner = duration(
            "akkumulertVentetidSaksbehandlerForTidligereVersjoner", "Akkumulert ventetid saksbehandler for tidligere versjoner", INTERNT,
        )
        val akkumulertVentetidSøkerForTidligereVersjoner = duration(
            "akkumulertVentetidSøkerForTidligereVersjoner", "Akkumulert ventetid søker for tidligere versjoner", INTERNT,
        )
        val akkumulertVentetidTekniskFeilForTidligereVersjoner = duration(
            "akkumulertVentetidTekniskFeilForTidligereVersjoner", "Akkumulert ventetid teknisk feil for tidligere versjoner", INTERNT,
        )
        val akkumulertVentetidArbeidsgiverForTidligereVersjoner = duration(
            "akkumulertVentetidArbeidsgiverForTidligereVersjoner", "Akkumulert ventetid arbeidsgiver for tidligere versjoner", INTERNT,
        )
        val akkumulertVentetidAnnetForTidligereVersjoner = duration(
            "akkumulertVentetidAnnetForTidligereVersjoner", "Akkumulert ventetid annet for tidligere versjoner", INTERNT,
        )
        val akkumulertVentetidAnnetIkkeSaksbehandlingstidForTidligereVersjoner = duration(
            "akkumulertVentetidAnnetIkkeSaksbehandlingstidForTidligereVersjoner",
            "Akkumulert ventetid annet (ikke saksbehandlingstid) for tidligere versjoner", INTERNT,
        )
        val akkumulertVentetidAnnetIkkeSaksbehandlingstid = duration(
            "akkumulertVentetidAnnetIkkeSaksbehandlingstid",
            "Hittil akkumulert ventetid på annet som ikke skal telle som saksbehandlingstid for denne oppgaven",
            UNDER_STREKEN,
            transientFeltutleder = K9SakVentetPåAnnetIkkeSaksbehandlingstidUtleder::class,
        )
        val akkumulertVentetidAnnet = duration(
            "akkumulertVentetidAnnet", "Hittil akkumulert ventetid på annet for denne oppgaven", UNDER_STREKEN,
            transientFeltutleder = K9SakVentetPåAnnetUtleder::class,
        )
        val akkumulertVentetidArbeidsgiver = duration(
            "akkumulertVentetidArbeidsgiver", "Hittil akkumulert ventetid på arbeidsgiver for denne oppgaven", UNDER_STREKEN,
            transientFeltutleder = K9SakVentetPåArbeidsgiverUtleder::class,
        )
        val akkumulertVentetidSaksbehandler = duration(
            "akkumulertVentetidSaksbehandler", "Hittil akkumulert ventetid på saksbehandler for denne oppgaven", UNDER_STREKEN,
            transientFeltutleder = K9SakVentetPåSaksbehandlerUtleder::class,
        )
        val akkumulertVentetidSøker = duration(
            "akkumulertVentetidSøker", "Hittil akkumulert ventetid på søker for denne oppgaven", UNDER_STREKEN,
            transientFeltutleder = K9SakVentetPåSøkerUtleder::class,
        )
        val akkumulertVentetidTekniskFeil = duration(
            "akkumulertVentetidTekniskFeil", "Hittil akkumulert ventetid på tekniske feil for denne oppgaven", UNDER_STREKEN,
            transientFeltutleder = K9SakVentetPåTekniskFeilUtleder::class,
        )
        val oppgavesaksbehandlingstid = duration(
            "oppgavesaksbehandlingstid", "Oppgavesaksbehandlingstid", UNDER_STREKEN,
            transientFeltutleder = K9SakOppgavesaksbehandlingstidUtleder::class,
        )
    }

    object Klage : Feltgruppe() {
        val oversendtKabalTidspunkt = timestamp(
            "oversendtKabalTidspunkt", "Tidspunkt for eventuell overføring til klageinstans", INTERNT,
            trunkerTilMikrosekunder = false,
        )
        val oversendtKlageinstansTidspunkt = timestamp(
            "oversendtKlageinstansTidspunkt", "Tidspunkt for eventuell overføring til klageinstans", INTERNT,
            trunkerTilMikrosekunder = false,
        )
    }

    object Tilbake : Feltgruppe() {
        val førsteFeilutbetalingDato = timestamptekst("førsteFeilutbetalingDato", "Første dato som har feilutbetaling", UNDER_STREKEN)
        val feilutbetaltBeløp = long("feilutbetaltBeløp", "Feilutbetalt beløp (kun tilbakekreving)", OVER_STREKEN)
    }

    object Punsj : Feltgruppe() {
        val journalfort = boolean("journalfort", "Journalført", OVER_STREKEN)
        val journalfortTidspunkt = timestamp("journalfortTidspunkt", "Journalført tidspunkt", UNDER_STREKEN, trunkerTilMikrosekunder = false)
        val journalpostId = string("journalpostId", "Journalpost-ID", UNDER_STREKEN)
    }
}
