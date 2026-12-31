package no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.mapper

import no.nav.k9.los.domeneadaptere.eventlager.EventLagret
import no.nav.k9.los.domeneadaptere.eventlager.Fagsystem
import no.nav.k9.los.domeneadaptere.eventmottak.ung.sak.UngSakEventDto
import no.nav.k9.los.domeneadaptere.eventmottak.ung.sak.UngSakMerknadType
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.kodeverk.AvpOppgavetypenavn
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.oppgavedefinisjon.AktivitetspengerFelter.Aksjonspunkt
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.oppgavedefinisjon.AktivitetspengerFelter.Behandling
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.oppgavedefinisjon.AktivitetspengerFelter.Sak
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.oppgavedefinisjon.AktivitetspengerFelter.Saksbehandling
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.oppgavedefinisjon.AktivitetspengerFelter.Soknad
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.oppgavedefinisjon.AktivitetspengerFelter.Vedtak
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.oppgavedefinisjon.AktivitetspengerFelter.Ventetid
import no.nav.k9.los.domeneadaptere.eventtiloppgave.avp.oppgavedefinisjon.AktivitetspengerOppgavetyper
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.typesikker.Feltverdier
import no.nav.k9.los.oppgavedefinisjon.typesikker.hent
import no.nav.k9.los.oppgavemottak.*
import no.nav.ung.kodeverk.behandling.BehandlingDel
import no.nav.ung.kodeverk.behandling.BehandlingResultatType
import no.nav.ung.kodeverk.behandling.BehandlingStatus
import no.nav.ung.kodeverk.behandling.BehandlingStegDel
import no.nav.ung.kodeverk.behandling.BehandlingStegType
import no.nav.ung.kodeverk.behandling.BehandlingType
import no.nav.ung.kodeverk.behandling.FagsakYtelseType
import no.nav.ung.kodeverk.behandling.aksjonspunkt.AksjonspunktDefinisjon
import no.nav.ung.kodeverk.behandling.aksjonspunkt.AksjonspunktKodeDefinisjon
import no.nav.ung.kodeverk.behandling.aksjonspunkt.AksjonspunktStatus
import no.nav.ung.kodeverk.behandling.aksjonspunkt.AksjonspunktType
import no.nav.ung.kodeverk.behandling.aksjonspunkt.Venteårsak
import no.nav.ung.kodeverk.hendelse.EventHendelse
import no.nav.ung.sak.kontrakt.aksjonspunkt.AksjonspunktTilstandDto

object SakEventTilOppgaveMapper {
    fun lagOppgaveDto(
        eventLagret: EventLagret.UngSak,
        forrigeOppgave: OppgaveV3?,
        eventnummer: Int
    ): NyOppgaveVersjonInnsending {
        if (eventLagret.fagsystem != Fagsystem.UNGSAK) {
            throw IllegalArgumentException("Kan kun mappe UNGSAK event til oppgave")
        }
        val event = eventLagret.eventDto
        if (FagsakYtelseType.fraKode(event.ytelseTypeKode) != FagsakYtelseType.AKTIVITETSPENGER) {
            throw IllegalArgumentException("Kan kun mappe AKTIVITETSPENGER ytelse til oppgave")
        }

        val oppgavetype = utledOppgavetype(event)
        val oppgaveDto = OppgaveDto(
            eksternId = event.eksternId.toString(),
            eksternVersjon = event.eventTid.toString(),
            type = oppgavetype,
            status = utledOppgavestatus(event),
            endretTidspunkt = event.eventTid,
            reservasjonsnøkkel = utledReservasjonsnokkel(eventLagret, erTilBeslutter(event)),
            feltverdier = lagFeltverdier(event, forrigeOppgave, oppgavetype),
        )

        return if (eventLagret.erVaskeevent) {
            VaskOppgaveversjon(dto = oppgaveDto, eventNummer = eventnummer)
        } else {
            NyOppgaveversjon(oppgaveDto)
        }
    }


    fun utledOppgavetype(event: UngSakEventDto): AvpOppgavetypenavn {
        if (event.eventHendelse == EventHendelse.AVSLUTTE_NAVKONTOR) {
            return AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL1
        }
        if (event.eventHendelse == EventHendelse.GJENOPPTA_NAVKONTOR) {
            return AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL2
        }
        if (event.behandlingSteg == null) { //Såvidt vi ser, kan første eller siste melding for en behandling mangle behandlingSteg. Vi antar at det er del 2 som gjelder da.
            return AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL2
        }

        when (BehandlingStegDel.utled(FagsakYtelseType.AKTIVITETSPENGER, BehandlingStegType.fraKode(event.behandlingSteg)).get()) {
            BehandlingDel.NAV_KONTOR -> return AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL1
            BehandlingDel.SENTRAL -> return AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL2
        }
    }

    fun utledOppgavestatus(event: UngSakEventDto): Oppgavestatus {
        if (event.eventHendelse == EventHendelse.AVSLUTTE_NAVKONTOR || event.eventHendelse == EventHendelse.GJENOPPTA_NAVKONTOR) {
            return Oppgavestatus.LUKKET
        }
        return when (BehandlingStatus.fraKode(event.behandlingStatus)) {
            BehandlingStatus.OPPRETTET -> Oppgavestatus.UAVKLART
            BehandlingStatus.AVSLUTTET -> Oppgavestatus.LUKKET
            BehandlingStatus.FATTER_VEDTAK,
            BehandlingStatus.IVERKSETTER_VEDTAK,
            BehandlingStatus.NAV_KONTOR_BESLUTTER_VILKÅR,
            BehandlingStatus.UTREDES -> {
                val harÅpentManueltAksjonspunkt: Boolean =
                    event.aksjonspunktTilstander
                        .filter { !AksjonspunktDefinisjon.fraKode(it.aksjonspunktKode()).erAutopunkt() }
                        .any { it.status == AksjonspunktStatus.OPPRETTET }
                val harÅpentAutopunkt: Boolean =
                    event.aksjonspunktTilstander
                        .filter { AksjonspunktDefinisjon.fraKode(it.aksjonspunktKode()).erAutopunkt() }
                        .any { it.status == AksjonspunktStatus.OPPRETTET }
                if (harÅpentAutopunkt) {
                    Oppgavestatus.VENTER
                } else if (harÅpentManueltAksjonspunkt) {
                    Oppgavestatus.AAPEN
                } else {
                    Oppgavestatus.UAVKLART
                }
            }

            else -> Oppgavestatus.UAVKLART
        }
    }

    fun utledReservasjonsnokkel(eventLagret: EventLagret.UngSak, tilBeslutter: Boolean): String {
        val event = eventLagret.eventDto
        val del = when (utledOppgavetype(event)) {
            AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL1 -> "del1"
            AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL2 -> "del2"
            AvpOppgavetypenavn.AKTIVITETSPENGERKLAGE,
            AvpOppgavetypenavn.AKTIVITETSPENGERTILBAKE -> throw IllegalStateException("Ugyldig oppgavetype for UNGSAK")
        }
        val behandlingtype = when (BehandlingType.fraKode(eventLagret.eventDto.behandlingTypeKode)) {
            BehandlingType.FØRSTEGANGSSØKNAD,
            BehandlingType.REVURDERING -> "b"

            BehandlingType.KLAGE,
            BehandlingType.ANKE -> "k"

            BehandlingType.TILBAKEKREVING,
            BehandlingType.REVURDERING_TILBAKEKREVING,
            BehandlingType.UDEFINERT -> throw IllegalStateException("Ugyldig behandlingstype for UNGSAK event: ${eventLagret.eventDto.behandlingTypeKode}")
        }
        return if (tilBeslutter) {
            "AKT_${behandlingtype}_${del}_${event.aktørId}_beslutter"
        } else {
            "AKT_${behandlingtype}_${del}_${event.aktørId}"
        }
    }

    private fun erTilBeslutter(event: UngSakEventDto): Boolean {
        return getåpneAksjonspunkter(event).firstOrNull { ap ->
            ap.aksjonspunktKode.equals(AksjonspunktDefinisjon.FATTER_VEDTAK.kode) ||
                    ap.aksjonspunktKode.equals(AksjonspunktDefinisjon.NAV_KONTOR_BESLUTTER_VILKÅR.kode)
        } != null
    }

    private fun getåpneAksjonspunkter(event: UngSakEventDto) =
        event.aksjonspunktTilstander.filter { aksjonspunktTilstand ->
            aksjonspunktTilstand.status.erÅpentAksjonspunkt()
        }

    private fun AksjonspunktTilstandDto.definisjon() = AksjonspunktDefinisjon.fraKode(aksjonspunktKode)

    private fun lagFeltverdier(
        event: UngSakEventDto,
        forrigeOppgave: OppgaveV3?,
        oppgavetype: AvpOppgavetypenavn,
    ): List<OppgaveFeltverdiDto> {
        val verdier = Feltverdier(AktivitetspengerOppgavetyper.hent(oppgavetype))
        mapEnkeltverdier(event, forrigeOppgave, oppgavetype, verdier)
        utledAksjonspunkter(event, verdier)
        utledTotrinnskontroll(event, verdier)
        utledAktivVentetid(event, verdier)
        return verdier.tilDto()
    }

    private fun mapEnkeltverdier(
        event: UngSakEventDto,
        forrigeOppgave: OppgaveV3?,
        oppgavetype: AvpOppgavetypenavn,
        verdier: Feltverdier,
    ) {
        verdier[Behandling.UUID] = event.eksternId.toString()
        verdier[Behandling.TYPEKODE] = BehandlingType.fraKode(event.behandlingTypeKode)
        verdier[Behandling.STATUS] = BehandlingStatus.fraKode(event.behandlingStatus)
        verdier[Behandling.STEG] = event.behandlingSteg
        verdier[Behandling.ARSAK] = event.behandlingsårsaker
        verdier[Behandling.RESULTATTYPE] = event.resultatType ?: BehandlingResultatType.IKKE_FASTSATT.kode

        event.nyeKrav?.let { verdier[Soknad.NYE_KRAV] = it }

        verdier[Sak.AKTOR_ID] = event.aktørId
        verdier[Sak.FAGSYSTEM] = event.fagsystem.kode
        verdier[Sak.SAKSNUMMER] = event.saksnummer
        verdier[Sak.MOTTATT_DATO] = event.eldsteDatoMedEndringFraSøker
            ?: forrigeOppgave?.hent(Sak.MOTTATT_DATO)
            ?: forrigeOppgave?.hent(Sak.REGISTRERT_DATO)
            ?: event.opprettetBehandling
        verdier[Sak.REGISTRERT_DATO] = forrigeOppgave?.hent(Sak.REGISTRERT_DATO)
            ?: event.opprettetBehandling

        verdier[Vedtak.DATO] = event.vedtaksdato ?: forrigeOppgave?.hent(Vedtak.DATO)
        verdier[Vedtak.YTELSESTYPE] = FagsakYtelseType.fraKode(event.ytelseTypeKode)
        verdier[Saksbehandling.BEHANDLENDE_ENHET] = when (utledOppgavetype(event)) {
            AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL1 -> event.navKontorbehandlendeEnhet

            AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL2,
            AvpOppgavetypenavn.AKTIVITETSPENGERKLAGE -> event.behandlendeEnhet

            AvpOppgavetypenavn.AKTIVITETSPENGERTILBAKE -> throw IllegalStateException("Ugyldig oppgavetype for UNGSAK")
        }

        verdier[Saksbehandling.LIGGER_HOS_BESLUTTER] = erTilBeslutter(event)
        verdier[Saksbehandling.UTENLANDSSAK] = UngSakMerknadType.UTENLANDSSAK in event.merknader
        verdier[Saksbehandling.HASTESAK] = UngSakMerknadType.HASTESAK in event.merknader
        verdier[Saksbehandling.HELAUTOMATISK] = event.aksjonspunktTilstander.none {
            val definisjon = it.definisjon()
            val gjelderOppgavetype = when (oppgavetype) {
                AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL1 ->
                    definisjon.aksjonspunktType == AksjonspunktType.NAV_KONTOR_MANUELL

                AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL2,
                AvpOppgavetypenavn.AKTIVITETSPENGERKLAGE ->
                    definisjon.aksjonspunktType != AksjonspunktType.NAV_KONTOR_MANUELL

                AvpOppgavetypenavn.AKTIVITETSPENGERTILBAKE -> throw IllegalStateException("Ugyldig oppgavetype for UNGSAK")
            }
            it.status == AksjonspunktStatus.UTFØRT &&
                    !definisjon.erAutopunkt() &&
                    gjelderOppgavetype
        }
        verdier[Saksbehandling.ANSVARLIG_BESLUTTER] = when (oppgavetype) {
            AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL1 -> event.navKontorBeslutter

            AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL2,
            AvpOppgavetypenavn.AKTIVITETSPENGERKLAGE -> event.ansvarligBeslutterForTotrinn

            AvpOppgavetypenavn.AKTIVITETSPENGERTILBAKE -> throw IllegalStateException("Ugyldig oppgavetype for UNGSAK")
        }
        verdier[Saksbehandling.ANSVARLIG_SAKSBEHANDLER] = when (oppgavetype) {
            AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL1 -> event.navKontorAnsvarligSaksbehandler

            AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL2,
            AvpOppgavetypenavn.AKTIVITETSPENGERKLAGE -> event.ansvarligSaksbehandlerForTotrinn

            AvpOppgavetypenavn.AKTIVITETSPENGERTILBAKE -> throw IllegalStateException("Ugyldig oppgavetype for UNGSAK")
        }
        (forrigeOppgave?.hent(Saksbehandling.TID_FORSTE_GANG_HOS_BESLUTTER)
            ?: event.eventTid.takeIf { erTilBeslutter(event) })
            ?.let { verdier[Saksbehandling.TID_FORSTE_GANG_HOS_BESLUTTER] = it }
    }

    private fun utledAksjonspunkter(event: UngSakEventDto, verdier: Feltverdier) {
        val åpneAksjonspunkter = getåpneAksjonspunkter(event).map { it.definisjon() }

        verdier[Aksjonspunkt.ALLE] = event.aksjonspunktTilstander.map { it.definisjon().kode }
        verdier[Aksjonspunkt.AKTIVE] = åpneAksjonspunkter.map { it.kode }
        if (åpneAksjonspunkter.isNotEmpty()) {
            verdier[Aksjonspunkt.LOSBART] = event.behandlingSteg?.let { steg ->
                åpneAksjonspunkter.firstOrNull { !it.erAutopunkt() && it.behandlingSteg?.kode == steg }?.kode
            }
        }
        verdier[Aksjonspunkt.FREMTIDIG] = åpneAksjonspunkter.filter {
            !it.erAutopunkt() && (it.behandlingSteg == null || it.behandlingSteg.kode != event.behandlingSteg)
        }.map { it.kode }
        verdier[Aksjonspunkt.UTFORT] = event.aksjonspunktTilstander
            .filter { it.status == AksjonspunktStatus.UTFØRT }
            .map { it.definisjon().kode }
        verdier[Aksjonspunkt.AVBRUTT] = event.aksjonspunktTilstander
            .filter { it.status == AksjonspunktStatus.AVBRUTT }
            .map { it.definisjon().kode }
    }

    private fun utledTotrinnskontroll(event: UngSakEventDto, verdier: Feltverdier) {
        val del = when (utledOppgavetype(event)) {
            AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL1 -> "del1"
            AvpOppgavetypenavn.AKTIVITETSPENGERORDINÆRDEL2 -> "del2"
            AvpOppgavetypenavn.AKTIVITETSPENGERKLAGE,
            AvpOppgavetypenavn.AKTIVITETSPENGERTILBAKE -> throw IllegalStateException("Ugyldig oppgavetype for UNGSAK")
        }
        when (del) {
            "del1" -> verdier[Vedtak.TOTRINNSKONTROLL] = event.aksjonspunktTilstander.any { aksjonspunktTilstandDto ->
                (aksjonspunktTilstandDto.aksjonspunktKode.equals(AksjonspunktKodeDefinisjon.NAV_KONTOR_BESLUTTER_VILKÅR_KODE) ||
                        aksjonspunktTilstandDto.aksjonspunktKode.equals(AksjonspunktKodeDefinisjon.NAV_KONTOR_FORESLÅR_VILKÅR_KODE)) &&
                        aksjonspunktTilstandDto.status != AksjonspunktStatus.AVBRUTT
            }

            "del2" -> verdier[Vedtak.TOTRINNSKONTROLL] = event.aksjonspunktTilstander.any { aksjonspunktTilstandDto ->
                (aksjonspunktTilstandDto.aksjonspunktKode.equals(AksjonspunktKodeDefinisjon.FATTER_VEDTAK_KODE) ||
                        aksjonspunktTilstandDto.aksjonspunktKode.equals(AksjonspunktKodeDefinisjon.FORESLÅ_VEDTAK_KODE)) &&
                        aksjonspunktTilstandDto.status != AksjonspunktStatus.AVBRUTT
            }
        }
    }

    private fun utledAktivVentetid(event: UngSakEventDto, verdier: Feltverdier) {
        val ventendeAksjonspunkt = getåpneAksjonspunkter(event)
            .filter { aksjonspunktTilstandDto ->
                aksjonspunktTilstandDto.venteårsak != null && aksjonspunktTilstandDto.venteårsak != Venteårsak.UDEFINERT &&
                        aksjonspunktTilstandDto.status == AksjonspunktStatus.OPPRETTET
            }
            .singleOrNull()

        verdier[Ventetid.AKTIV_ARSAK] = ventendeAksjonspunkt?.venteårsak
        verdier[Ventetid.AKTIV_FRIST] = ventendeAksjonspunkt?.fristTid
    }
}
