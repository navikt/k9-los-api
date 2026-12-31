package no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.oppgavedefinisjon

import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.kodeverk.AvpOppgavetypenavn
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.oppgavedefinisjon.AktivitetspengerFelter.Aksjonspunkt
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.oppgavedefinisjon.AktivitetspengerFelter.Behandling
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.oppgavedefinisjon.AktivitetspengerFelter.Sak
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.oppgavedefinisjon.AktivitetspengerFelter.Saksbehandling
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.oppgavedefinisjon.AktivitetspengerFelter.Soknad
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.oppgavedefinisjon.AktivitetspengerFelter.Vedtak
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.oppgavedefinisjon.AktivitetspengerFelter.Ventetid
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.oppgavedefinisjon.AktivitetspengerFelter.Tilbake
import no.nav.k9.los.oppgavedefinisjon.typesikker.Oppgavefeltsett
import no.nav.k9.los.oppgavedefinisjon.typesikker.Oppgavetypedefinisjon
import no.nav.k9.los.oppgavedefinisjon.typesikker.Oppgavetypekatalog

object AktivitetspengerOppgavetyper : Oppgavetypekatalog(AktivitetspengerFelter) {

    private val fellesfelter = Oppgavefeltsett {
        påkrevd(Behandling.UUID)
        påkrevd(Behandling.TYPEKODE)
        påkrevd(Behandling.STATUS)
        valgfri(Behandling.STEG)

        påkrevd(Sak.AKTOR_ID)
        påkrevd(Sak.FAGSYSTEM, visPåOppgave = false)
        påkrevd(Sak.SAKSNUMMER)
        valgfri(Sak.MOTTATT_DATO)
        valgfri(Sak.TID_SIDEN_MOTTATT_DATO)
        valgfri(Sak.REGISTRERT_DATO)

        påkrevd(Vedtak.YTELSESTYPE)

        valgfri(Aksjonspunkt.ALLE)
        valgfri(Aksjonspunkt.AKTIVE)
        valgfri(Aksjonspunkt.UTFORT)
        valgfri(Aksjonspunkt.AVBRUTT)

        valgfri(Saksbehandling.ANSVARLIG_SAKSBEHANDLER)
        valgfri(Saksbehandling.ANSVARLIG_BESLUTTER)
        valgfri(Saksbehandling.LIGGER_HOS_BESLUTTER)
        valgfri(Saksbehandling.TID_FORSTE_GANG_HOS_BESLUTTER)
        valgfri(Saksbehandling.BEHANDLENDE_ENHET)
        valgfri(Saksbehandling.HELAUTOMATISK)
    }

    private fun fagsakUrl(frontendUrl: String) = "$frontendUrl/fagsak/{${Sak.SAKSNUMMER.id}}/"

    val ORDINÆR_DEL1 = Oppgavetypedefinisjon(AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL1.kode, ::fagsakUrl) {
        inkluder(fellesfelter)
        valgfri(Aksjonspunkt.LOSBART)
        valgfri(Aksjonspunkt.FREMTIDIG)
        valgfri(Behandling.ARSAK)
        påkrevd(Behandling.RESULTATTYPE)
        valgfri(Soknad.NYE_KRAV)
        valgfri(Vedtak.DATO)
        påkrevd(Vedtak.TOTRINNSKONTROLL)
        valgfri(Saksbehandling.HASTESAK)
        valgfri(Saksbehandling.UTENLANDSSAK)
        valgfri(Ventetid.AKTIV_ARSAK)
        valgfri(Ventetid.AKTIV_FRIST)
    }

    val ORDINÆR_DEL2 = Oppgavetypedefinisjon(AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL2.kode, ::fagsakUrl) {
        inkluder(fellesfelter)
        valgfri(Aksjonspunkt.LOSBART)
        valgfri(Aksjonspunkt.FREMTIDIG)
        valgfri(Behandling.ARSAK)
        påkrevd(Behandling.RESULTATTYPE)
        valgfri(Soknad.NYE_KRAV)
        valgfri(Vedtak.DATO)
        påkrevd(Vedtak.TOTRINNSKONTROLL)
        valgfri(Saksbehandling.HASTESAK)
        valgfri(Saksbehandling.UTENLANDSSAK)
        valgfri(Ventetid.AKTIV_ARSAK)
        valgfri(Ventetid.AKTIV_FRIST)
    }

    val TILBAKE = Oppgavetypedefinisjon(AvpOppgavetypenavn.AKTIVITETSPENGERTILBAKE.kode, ::fagsakUrl) {
        inkluder(fellesfelter)
        valgfri(Tilbake.FORSTE_FEILUTBETALING)
        valgfri(Tilbake.FEILUTBETALT_BELOP)
        valgfri(Tilbake.LOSBARE)
        valgfri(Tilbake.UTFORTE)
        valgfri(Tilbake.AVBRUTTE)
    }

    //TODO: klage
    override val oppgavetyper = listOf(ORDINÆR_DEL1, ORDINÆR_DEL2, TILBAKE)

    fun hent(oppgavetype: AvpOppgavetypenavn) = hent(oppgavetype.kode)
}
