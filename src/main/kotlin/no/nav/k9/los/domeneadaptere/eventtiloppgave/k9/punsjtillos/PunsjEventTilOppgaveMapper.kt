package no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.punsjtillos

import no.nav.k9.kodeverk.behandling.aksjonspunkt.AksjonspunktStatus
import no.nav.k9.los.domeneadaptere.eventlager.EventLagret
import no.nav.k9.los.domeneadaptere.eventlager.Fagsystem
import no.nav.k9.los.domeneadaptere.eventmottak.k9.punsj.K9PunsjEventDto
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.kodeverk.K9FagsakYtelseType
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.kodeverk.K9Oppgavetypenavn
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.oppgavedefinisjon.K9Felter
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.oppgavedefinisjon.K9Oppgavetyper
import no.nav.k9.los.kodeverk.BehandlingType
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.typesikker.Feltverdier
import no.nav.k9.los.oppgavedefinisjon.typesikker.hent
import no.nav.k9.los.oppgavemottak.*

object PunsjEventTilOppgaveMapper {
    fun lagOppgaveDto(eventLagret: EventLagret.K9Punsj, forrigeOppgave: OppgaveV3?): NyOppgaveVersjonInnsending {
        if (eventLagret.fagsystem != Fagsystem.PUNSJ) {
            throw IllegalStateException()
        }
        val event = eventLagret.eventDto

        return NyOppgaveversjon(
            dto = OppgaveDto(
                eksternId = event.eksternId.toString(),
                eksternVersjon = event.eventTid.toString(),
                type = K9Oppgavetypenavn.PUNSJ,
                status = utledOppgavestatus(event),
                endretTidspunkt = event.eventTid,
                reservasjonsnøkkel = utledReservasjonsnøkkel(eventLagret),
                feltverdier = lagFeltverdier(event, forrigeOppgave)
            )
        )
    }

    fun lagOppgaveDto(event: K9PunsjEventDto, forrigeOppgave: OppgaveV3?): OppgaveDto {
        return OppgaveDto(
            eksternId = event.eksternId.toString(),
            eksternVersjon = event.eventTid.toString(),
            type = K9Oppgavetypenavn.PUNSJ,
            status = utledOppgavestatus(event),
            endretTidspunkt = event.eventTid,
            reservasjonsnøkkel = utledReservasjonsnøkkel(event),
            feltverdier = lagFeltverdier(event, forrigeOppgave)
        )
    }

    fun utledOppgavestatus(event: K9PunsjEventDto): Oppgavestatus {
        return if (event.sendtInn == true || event.status == Oppgavestatus.LUKKET || event.aksjonspunktKoderMedStatusListe.isEmpty()) {
            Oppgavestatus.LUKKET
        } else if (oppgaveSkalHaVentestatus(event)) {
            Oppgavestatus.VENTER
        } else {
            Oppgavestatus.AAPEN
        }
    }

    fun utledReservasjonsnøkkel(eventLagret: EventLagret.K9Punsj): String {
        return utledReservasjonsnøkkel(eventLagret.eventDto)
    }

    fun utledReservasjonsnøkkel(eventDto: K9PunsjEventDto): String {
        return "K9_p_${eventDto.eksternId}"
    }

    private fun oppgaveSkalHaVentestatus(event: K9PunsjEventDto): Boolean {
        return event.aksjonspunktKoderMedStatusListe.filter { entry -> entry.value == AksjonspunktStatus.OPPRETTET.kode }
            .containsKey("MER_INFORMASJON")
    }

    private fun lagFeltverdier(
        event: K9PunsjEventDto,
        forrigeOppgave: OppgaveV3?
    ): List<OppgaveFeltverdiDto> {
        val verdier = Feltverdier(K9Oppgavetyper.PUNSJ)
        val journalførtTidspunkt =
            forrigeOppgave?.hent(K9Felter.Punsj.journalfortTidspunkt) ?: event.journalførtTidspunkt

        event.aktørId?.let { verdier[K9Felter.Sak.aktorId] = it.aktørId }
        event.pleietrengendeAktørId?.let { verdier[K9Felter.Sak.pleietrengendeAktorId] = it }
        verdier[K9Felter.Behandling.behandlingTypekode] =
            event.type ?: forrigeOppgave?.hent(K9Felter.Behandling.behandlingTypekode) ?: BehandlingType.UKJENT.kode
        verdier[K9Felter.Sak.ytelsestype] =
            event.ytelse ?: forrigeOppgave?.hent(K9Felter.Sak.ytelsestype) ?: K9FagsakYtelseType.UKJENT.kode
        event.ferdigstiltAv?.let { verdier[K9Felter.Saksbehandling.ansvarligSaksbehandler] = it }
        verdier[K9Felter.Punsj.journalpostId] = event.journalpostId.verdi.toString()
        verdier[K9Felter.Punsj.journalfortTidspunkt] = journalførtTidspunkt
        verdier[K9Felter.Punsj.journalfort] = journalførtTidspunkt != null
        verdier[K9Felter.Sak.registrertDato] =
            forrigeOppgave?.hent(K9Felter.Sak.registrertDato) ?: event.eventTid
        verdier[K9Felter.Sak.mottattDato] =
            forrigeOppgave?.hent(K9Felter.Sak.mottattDato) ?: event.eventTid
        verdier[K9Felter.Behandling.helautomatiskBehandlet] = false
        return verdier.tilDto()
    }
}
