package no.nav.k9.los.domeneadaptere.eventtiloppgave.ung.oppgavedefinisjon

import no.nav.k9.los.domeneadaptere.eventtiloppgave.ung.kodeverk.UngBehandlendeEnhet
import no.nav.k9.los.domeneadaptere.eventtiloppgave.ung.kodeverk.UngFagsystem
import no.nav.k9.los.domeneadaptere.eventmottak.ung.tilbake.TilbakeAksjonspunkt
import no.nav.k9.los.oppgavedefinisjon.feltdefinisjon.Synlighet.INTERNT
import no.nav.k9.los.oppgavedefinisjon.feltdefinisjon.Synlighet.OVER_STREKEN
import no.nav.k9.los.oppgavedefinisjon.feltdefinisjon.Synlighet.UNDER_STREKEN
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgavedefinisjon.typesikker.Feltgruppe
import no.nav.k9.los.oppgavedefinisjon.typesikker.Feltkatalog
import no.nav.k9.los.oppgaveuthenting.query.mapping.transientfeltutleder.UngdomsprogramytelsenTidSidenMottattDatoUtleder
import no.nav.ung.kodeverk.behandling.BehandlingResultatType
import no.nav.ung.kodeverk.behandling.BehandlingStatus
import no.nav.ung.kodeverk.behandling.BehandlingStegType
import no.nav.ung.kodeverk.behandling.BehandlingType
import no.nav.ung.kodeverk.behandling.BehandlingÅrsakType
import no.nav.ung.kodeverk.behandling.FagsakYtelseType
import no.nav.ung.kodeverk.behandling.aksjonspunkt.AksjonspunktDefinisjon
import no.nav.ung.kodeverk.behandling.aksjonspunkt.Venteårsak

object UngdomsprogramytelsenFelter : Feltkatalog(Områder.UNGDOMSPROGRAMYTELSEN) {
    override val grupper get() = listOf(Behandling, Soknad, Sak, Vedtak, Aksjonspunkt, Saksbehandling, Ventetid, Tilbake)

    object Behandling : Feltgruppe() {
        val UUID = string("behandlingUuid", "Behandling", INTERNT)
        val TYPEKODE = kode("behandlingTypekode", "Behandlingstype", OVER_STREKEN, BehandlingType::class)
        val STATUS = kode("behandlingsstatus", "Behandlingsstatus", UNDER_STREKEN, BehandlingStatus::class)
        val STEG = string("behandlingssteg", "Behandlingssteg", UNDER_STREKEN, kodeverk = BehandlingStegType::class)
        val ARSAK = stringliste("behandlingsårsak", "Behandlingsårsak", OVER_STREKEN, kodeverk = BehandlingÅrsakType::class)
        val RESULTATTYPE = string("resultattype", "Resultattype", UNDER_STREKEN, kodeverk = BehandlingResultatType::class)
    }

    object Soknad : Feltgruppe() {
        val NYE_KRAV = boolean("nyeKrav", "Søknad inneholder nye perioder", OVER_STREKEN)
    }

    object Sak : Feltgruppe() {
        val AKTOR_ID = string("aktorId", "Søkers aktør-ID", INTERNT)
        val FAGSYSTEM = string("fagsystem", "Fagsystem", UNDER_STREKEN, kodeverk = UngFagsystem::class)
        val SAKSNUMMER = string("saksnummer", "Saksnummer", UNDER_STREKEN)
        val MOTTATT_DATO = timestamp("mottattDato", "Mottatt dato", UNDER_STREKEN)
        val TID_SIDEN_MOTTATT_DATO = duration(
            "tidSidenMottattDato", "Dager siden mottatt dato", OVER_STREKEN,
            transientFeltutleder = UngdomsprogramytelsenTidSidenMottattDatoUtleder::class,
        )
        val REGISTRERT_DATO = timestamp("registrertDato", "Registrert dato", UNDER_STREKEN)
    }

    object Vedtak : Feltgruppe() {
        val DATO = dato("vedtaksdato", "Vedtaksdato", UNDER_STREKEN)
        val YTELSESTYPE = kode("ytelsestype", "Ytelsestype", OVER_STREKEN, FagsakYtelseType::class)
        val BEHANDLENDE_ENHET = string("behandlendeEnhet", "Behandlende enhet", UNDER_STREKEN, kodeverk = UngBehandlendeEnhet::class)
        val TOTRINNSKONTROLL = boolean("totrinnskontroll", "Må gjennom totrinnskontroll", UNDER_STREKEN)
    }

    object Aksjonspunkt : Feltgruppe() {
        val ALLE = stringliste(
            "aksjonspunkt", "Løsbare, fremtidige og tidligere aksjonspunkt", UNDER_STREKEN, kodeverk = AksjonspunktDefinisjon::class,
            beskrivelse = "Løsbare- (se aksjonspunkt som kan løses), fremtidige- (se Løsbare og fremtidige aksjonspunkt) og løste aksjonspunkt",
        )
        val AKTIVE = stringliste(
            "aktivtAksjonspunkt", "Løsbare og fremtidige aksjonspunkt", UNDER_STREKEN, kodeverk = AksjonspunktDefinisjon::class,
            beskrivelse = "Løsbare aksjonspunkt (se aksjonspunkt som kan løses) og åpne aksjonspunkter som kan løses først når behandlingen når riktig steg",
        )
        val LOSBART = string(
            "løsbartAksjonspunkt", "Aksjonspunkt: løsbart", OVER_STREKEN, kodeverk = AksjonspunktDefinisjon::class,
            beskrivelse = "Åpne aksjonspunkt som er løsbart akkurat nå, fordi de hører til steget behandlingen står i",
        )
        val UTFORT = stringliste(
            "utførtAksjonspunkt", "Aksjonspunkt: utførte", UNDER_STREKEN, kodeverk = AksjonspunktDefinisjon::class,
            beskrivelse = "Aksjonspunkter som er utført",
        )
        val AVBRUTT = stringliste(
            "avbruttAksjonspunkt", "Aksjonspunkt: avbrutte", UNDER_STREKEN, kodeverk = AksjonspunktDefinisjon::class,
            beskrivelse = "Aksjonspunkter som er avbrutt",
        )
        val FREMTIDIG = stringliste(
            "fremtidigAksjonspunkt", "Aksjonspunkt: fremtidige", UNDER_STREKEN, kodeverk = AksjonspunktDefinisjon::class,
            beskrivelse = "Åpne aksjonspunkter som ikke kan løses i steget behandlingen står i nå",
        )
    }

    object Saksbehandling : Feltgruppe() {
        val ANSVARLIG_SAKSBEHANDLER = string("ansvarligSaksbehandler", "Ansvarlig saksbehandler", UNDER_STREKEN)
        val ANSVARLIG_BESLUTTER = string("ansvarligBeslutter", "Ansvarlig beslutter", UNDER_STREKEN)
        val LIGGER_HOS_BESLUTTER = boolean("liggerHosBeslutter", "Til beslutter", OVER_STREKEN)
        val TID_FORSTE_GANG_HOS_BESLUTTER = timestamp(
            "tidFørsteGangHosBeslutter", "Tidspunkt oppgaven gikk til beslutter første gang", OVER_STREKEN,
        )
        val HELAUTOMATISK = boolean("helautomatisk", "Helautomatisk behandlet", OVER_STREKEN)
        val HASTESAK = boolean("hastesak", "Hastesak", OVER_STREKEN)
        val UTENLANDSSAK = boolean("utenlandssak", "Utenlandssak", OVER_STREKEN)
    }

    object Ventetid : Feltgruppe() {
        val AKTIV_ARSAK = kode("aktivVenteårsak", "Aktiv venteårsak", UNDER_STREKEN, Venteårsak::class)
        val AKTIV_FRIST = timestamp("aktivVentefrist", "Aktiv ventefrist", UNDER_STREKEN)
    }

    object Tilbake : Feltgruppe() {
        val FORSTE_FEILUTBETALING = dato("førsteFeilutbetalingDato", "Første feilutbetaling", UNDER_STREKEN)
        val FEILUTBETALT_BELOP = string("feilutbetaltBeløp", "Feilutbetalt beløp", OVER_STREKEN)
        val LOSBARE = stringliste("tilbakeLøsbartAksjonspunkt", "Løsbare aksjonspunkter", OVER_STREKEN, kodeverk = TilbakeAksjonspunkt::class)
        val UTFORTE = stringliste("tilbakeUtførtAksjonspunkt", "Utførte aksjonspunkter", UNDER_STREKEN, kodeverk = TilbakeAksjonspunkt::class)
        val AVBRUTTE = stringliste("tilbakeAvbruttAksjonspunkt", "Avbrutte aksjonspunkter", UNDER_STREKEN, kodeverk = TilbakeAksjonspunkt::class)
    }
}
