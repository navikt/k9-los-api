package no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.tilbaketillos

import no.nav.k9.kodeverk.behandling.BehandlingResultatType
import no.nav.k9.los.domeneadaptere.eventlager.EventLagret
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.kodeverk.K9Oppgavetypenavn
import no.nav.k9.los.domeneadaptere.eventmottak.k9.tilbakekrav.AksjonspunktDefinisjonK9Tilbake
import no.nav.k9.los.domeneadaptere.eventmottak.k9.tilbakekrav.K9TilbakeEventDto
import no.nav.k9.los.kodeverk.AksjonspunktStatus
import no.nav.k9.los.kodeverk.AksjonspunktStatus.OPPRETTET
import no.nav.k9.los.kodeverk.BehandlingStatus
import no.nav.k9.los.domeneadaptere.eventlager.Fagsystem
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.oppgavedefinisjon.K9Felter
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.oppgavedefinisjon.K9Oppgavetyper
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.typesikker.Feltverdier
import no.nav.k9.los.oppgavedefinisjon.typesikker.hent
import no.nav.k9.los.oppgavemottak.*
import org.jetbrains.annotations.VisibleForTesting
import java.time.temporal.ChronoUnit

object TilbakeEventTilOppgaveMapper {
    fun lagOppgaveDto(
        eventLagret: EventLagret.K9Tilbake,
        forrigeOppgave: OppgaveV3?,
        eventnummer: Int
    ): NyOppgaveVersjonInnsending {
        if (eventLagret.fagsystem != Fagsystem.K9TILBAKE) {
            throw IllegalArgumentException("Fagsystem er ikke TILBAKE")
        }
        val event = eventLagret.eventDto
        val oppgaveDto = OppgaveDto(
            eksternId = event.eksternId.toString(),
            eksternVersjon = event.eventTid.toString(),
            type = K9Oppgavetypenavn.TILBAKE,
            status = utledOppgavestatus(event),
            endretTidspunkt = event.eventTid,
            reservasjonsnøkkel = utledReservasjonsnøkkel(event, erTilBeslutter(event)),
            feltverdier = lagFeltverdier(event, forrigeOppgave)
        )

        if (eventLagret.erVaskeevent) {
            return VaskOppgaveversjon(
                dto = oppgaveDto,
                eventNummer = eventnummer
            )
        } else {
            return NyOppgaveversjon(oppgaveDto)
        }
    }

    fun lagOppgaveDto(event: K9TilbakeEventDto, forrigeOppgave: OppgaveV3?) =
        OppgaveDto(
            eksternId = event.eksternId.toString(),
            eksternVersjon = event.eventTid.toString(),
            type = K9Oppgavetypenavn.TILBAKE,
            status = utledOppgavestatus(event),
            endretTidspunkt = event.eventTid,
            reservasjonsnøkkel = utledReservasjonsnøkkel(event, erTilBeslutter(event)),
            feltverdier = lagFeltverdier(event, forrigeOppgave)
        )

    fun utledReservasjonsnøkkel(eventLagret: EventLagret.K9Tilbake, erTilBeslutter: Boolean): String {
        return utledReservasjonsnøkkel(eventLagret.eventDto, erTilBeslutter)
    }

    fun utledReservasjonsnøkkel(event: K9TilbakeEventDto, erTilBeslutter: Boolean): String {
        return lagNøkkelAktør(event, erTilBeslutter)
    }

    @VisibleForTesting
    fun utledOppgavestatus(event: K9TilbakeEventDto): Oppgavestatus {
        return when (BehandlingStatus.fraKode(event.behandlingStatus)) {
            BehandlingStatus.OPPRETTET -> Oppgavestatus.UAVKLART
            BehandlingStatus.AVSLUTTET -> Oppgavestatus.LUKKET
            BehandlingStatus.FATTER_VEDTAK,
            BehandlingStatus.IVERKSETTER_VEDTAK,
            BehandlingStatus.UTREDES -> {
                val harÅpentAutopunkt =
                    event.aksjonspunktKoderMedStatusListe.any {
                        it.value == OPPRETTET.kode && AksjonspunktDefinisjonK9Tilbake.fraKode(
                            it.key
                        ).erAutopunkt
                    }
                val harÅpentAksjonspunkt =
                    event.aksjonspunktKoderMedStatusListe.any {
                        it.value == OPPRETTET.kode && !AksjonspunktDefinisjonK9Tilbake.fraKode(
                            it.key
                        ).erAutopunkt
                    }

                if (harÅpentAutopunkt) {
                    Oppgavestatus.VENTER
                } else if (harÅpentAksjonspunkt) {
                    Oppgavestatus.AAPEN
                } else {
                    Oppgavestatus.UAVKLART
                }
            }

            BehandlingStatus.SATT_PÅ_VENT,
            BehandlingStatus.LUKKET,
            BehandlingStatus.SENDT_INN -> throw IllegalStateException("Punsj-statuser ikke lov på tilbakekravsbehandling")
        }
    }

    private fun lagNøkkelAktør(event: K9TilbakeEventDto, tilBeslutter: Boolean): String {
        return if (tilBeslutter) {
            "K9_t_${event.ytelseTypeKode}_${event.aktørId}_beslutter"
        } else {
            "K9_t_${event.ytelseTypeKode}_${event.aktørId}"
        }
    }

    private fun erTilBeslutter(event: K9TilbakeEventDto): Boolean {
        return event.aksjonspunktKoderMedStatusListe.any {
            it.value == OPPRETTET.kode && AksjonspunktDefinisjonK9Tilbake.fraKode(it.key) == AksjonspunktDefinisjonK9Tilbake.FATTE_VEDTAK
        } && event.aksjonspunktKoderMedStatusListe.none {
            it.value == OPPRETTET.kode && AksjonspunktDefinisjonK9Tilbake.fraKode(it.key) == AksjonspunktDefinisjonK9Tilbake.FORESLÅ_VEDTAK
        }

    }

    private fun lagFeltverdier(
        event: K9TilbakeEventDto,
        forrigeOppgave: OppgaveV3?
    ): List<OppgaveFeltverdiDto> {
        val verdier = Feltverdier(K9Oppgavetyper.TILBAKE)
        mapEnkeltverdier(event, forrigeOppgave, verdier)

        utledAksjonspunkter(event, verdier)
        utledUtførteAksjonspunkter(event, verdier)
        utledAvbrutteAksjonspunkter(event, verdier)
        utledAutomatiskBehandletFlagg(event, verdier)
        return verdier.tilDto()
    }

    private fun mapEnkeltverdier(
        event: K9TilbakeEventDto,
        forrigeOppgave: OppgaveV3?,
        verdier: Feltverdier
    ) {
        verdier[K9Felter.Saksbehandling.liggerHosBeslutter] = erTilBeslutter(event)
        verdier[K9Felter.Behandling.behandlingUuid] = event.eksternId.toString()
        verdier[K9Felter.Sak.aktorId] = event.aktørId
        verdier[K9Felter.Sak.fagsystem] = event.fagsystem
        verdier[K9Felter.Sak.saksnummer] = event.saksnummer
        verdier[K9Felter.Behandling.resultattype] = event.resultatType ?: BehandlingResultatType.IKKE_FASTSATT.kode
        verdier[K9Felter.Sak.ytelsestype] = event.ytelseTypeKode
        verdier[K9Felter.Behandling.behandlingsstatus] = event.behandlingStatus ?: BehandlingStatus.UTREDES.kode
        verdier[K9Felter.Behandling.behandlingssteg] = event.behandlingSteg
        verdier[K9Felter.Behandling.behandlingTypekode] = event.behandlingTypeKode
        verdier[K9Felter.Saksbehandling.ansvarligBeslutter] =
            event.ansvarligBeslutterIdent ?: forrigeOppgave?.hent(K9Felter.Saksbehandling.ansvarligBeslutter)
        verdier[K9Felter.Saksbehandling.ansvarligSaksbehandler] =
            event.ansvarligSaksbehandlerIdent ?: forrigeOppgave?.hent(K9Felter.Saksbehandling.ansvarligSaksbehandler)
        verdier[K9Felter.Sak.registrertDato] = forrigeOppgave?.hent(K9Felter.Sak.registrertDato)
            ?: event.opprettetBehandling.truncatedTo(ChronoUnit.SECONDS)
        verdier[K9Felter.Sak.mottattDato] = forrigeOppgave?.hent(K9Felter.Sak.mottattDato)
            ?: event.opprettetBehandling.truncatedTo(ChronoUnit.SECONDS)
        verdier[K9Felter.Tilbake.feilutbetaltBeløp] =
            event.feilutbetaltBeløp ?: forrigeOppgave?.hent(K9Felter.Tilbake.feilutbetaltBeløp)
        // Historical values and incoming events include legacy non-ISO encodings; retain the raw string.
        verdier[K9Felter.Tilbake.førsteFeilutbetalingDato] =
            event.førsteFeilutbetaling ?: forrigeOppgave?.hent(K9Felter.Tilbake.førsteFeilutbetalingDato)
        utledTidFørsteGangHosBeslutter(forrigeOppgave, event)?.let {
            verdier[K9Felter.Saksbehandling.tidFørsteGangHosBeslutter] = it
        }
    }

    @VisibleForTesting
    fun utledTidFørsteGangHosBeslutter(
        forrigeOppgave: OppgaveV3?,
        event: K9TilbakeEventDto
    ) = forrigeOppgave?.hent(K9Felter.Saksbehandling.tidFørsteGangHosBeslutter)
        ?: event.eventTid.takeIf { erTilBeslutter(event) }?.toString()

    private fun utledAutomatiskBehandletFlagg(
        event: K9TilbakeEventDto,
        verdier: Feltverdier
    ) {
        val harUtførtManueltAksjonspunkt = event.aksjonspunktKoderMedStatusListe
            .filter { it.value == AksjonspunktStatus.UTFØRT.kode }
            .map { AksjonspunktDefinisjonK9Tilbake.fraKode(it.key) }.any { !it.erAutopunkt }

        verdier[K9Felter.Behandling.helautomatiskBehandlet] = !harUtførtManueltAksjonspunkt
    }

    private fun utledAksjonspunkter(
        event: K9TilbakeEventDto,
        verdier: Feltverdier
    ) {
        val løsbareAksjonspunkter = event.aksjonspunktKoderMedStatusListe
            .filter { it.value == OPPRETTET.kode }
            .map { AksjonspunktDefinisjonK9Tilbake.fraKode(it.key) }
            .filter { !it.erAutopunkt }

        verdier.settFlere(K9Felter.Aksjonspunkt.løsbartAksjonspunkt, løsbareAksjonspunkter.map { it.kode })
    }

    private fun utledUtførteAksjonspunkter(
        event: K9TilbakeEventDto,
        verdier: Feltverdier
    ) {
        val utførte = event.aksjonspunktKoderMedStatusListe
            .filter { it.value == AksjonspunktStatus.UTFØRT.kode }

        verdier[K9Felter.Aksjonspunkt.utførtAksjonspunkt] = utførte.map { it.key }
    }

    private fun utledAvbrutteAksjonspunkter(
        event: K9TilbakeEventDto,
        verdier: Feltverdier
    ) {
        val avbrutte = event.aksjonspunktKoderMedStatusListe
            .filter { it.value == AksjonspunktStatus.AVBRUTT.kode }

        verdier[K9Felter.Aksjonspunkt.avbruttAksjonspunkt] = avbrutte.map { it.key }
    }
}
