package no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.klagetillos

import no.nav.k9.klage.kodeverk.behandling.BehandlingResultatType
import no.nav.k9.klage.kodeverk.behandling.BehandlingStatus
import no.nav.k9.klage.kodeverk.behandling.BehandlingStegType
import no.nav.k9.klage.kodeverk.behandling.BehandlingÅrsakType
import no.nav.k9.klage.kodeverk.behandling.aksjonspunkt.AksjonspunktDefinisjon
import no.nav.k9.klage.kodeverk.behandling.aksjonspunkt.AksjonspunktStatus
import no.nav.k9.klage.kodeverk.behandling.aksjonspunkt.AksjonspunktType
import no.nav.k9.klage.kodeverk.behandling.aksjonspunkt.Venteårsak
import no.nav.k9.klage.kontrakt.behandling.oppgavetillos.Aksjonspunkttilstand
import no.nav.k9.los.domeneadaptere.eventlager.EventLagret
import no.nav.k9.los.domeneadaptere.eventlager.Fagsystem
import no.nav.k9.los.domeneadaptere.eventmottak.k9.klage.K9KlageEventDto
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.kodeverk.K9Oppgavetypenavn
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.oppgavedefinisjon.K9Felter
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.oppgavedefinisjon.K9Oppgavetyper
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.typesikker.Feltverdier
import no.nav.k9.los.oppgavedefinisjon.typesikker.hent
import no.nav.k9.los.oppgavemottak.*
import org.jetbrains.annotations.VisibleForTesting

object KlageEventTilOppgaveMapper {
    internal fun lagOppgaveDto(
        eventLagret: EventLagret.K9Klage,
        forrigeOppgave: OppgaveV3?,
        eventnummer: Int,
    ): NyOppgaveVersjonInnsending {
        if (eventLagret.fagsystem != Fagsystem.K9KLAGE) {
            throw IllegalArgumentException("Fagsystem er ikke KLAGE")
        }
        val event = eventLagret.eventDto

        val oppgaveDto = OppgaveDto(
            eksternId = event.eksternId.toString(),
            eksternVersjon = event.eventTid.toString(),
            type = K9Oppgavetypenavn.KLAGE,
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
            return NyOppgaveversjon(
                dto = oppgaveDto
            )
        }
    }


    const val KLAGE_PREFIX = "KLAGE"
    const val KLAGE_PREFIX_VISNING = "Klage - "

    private val MANUELLE_AKSJONSPUNKTER = AksjonspunktDefinisjon.values().filter { aksjonspunktDefinisjon ->
        aksjonspunktDefinisjon.aksjonspunktType == AksjonspunktType.MANUELL
    }.map { aksjonspunktDefinisjon -> aksjonspunktDefinisjon.kode }

    private val AUTOPUNKTER = AksjonspunktDefinisjon.values().filter { aksjonspunktDefinisjon ->
        aksjonspunktDefinisjon.aksjonspunktType == AksjonspunktType.AUTOPUNKT
    }.map { aksjonspunktDefinisjon -> aksjonspunktDefinisjon.kode }

    internal fun lagOppgaveDto(
        event: K9KlageEventDto,
        forrigeOppgave: OppgaveV3?
    ) = OppgaveDto(
        eksternId = event.eksternId.toString(),
        eksternVersjon = event.eventTid.toString(),
        type = K9Oppgavetypenavn.KLAGE,
        status = utledOppgavestatus(event),
        endretTidspunkt = event.eventTid,
        reservasjonsnøkkel = utledReservasjonsnøkkel(event, erTilBeslutter(event)),
        feltverdier = lagFeltverdier(event, forrigeOppgave)
    )

    fun utledOppgavestatus(event: K9KlageEventDto): Oppgavestatus {
        return when (BehandlingStatus.fraKode(event.behandlingStatus)) {
            BehandlingStatus.OPPRETTET -> Oppgavestatus.UAVKLART
            BehandlingStatus.AVSLUTTET -> Oppgavestatus.LUKKET
            BehandlingStatus.FATTER_VEDTAK, BehandlingStatus.IVERKSETTER_VEDTAK, BehandlingStatus.UTREDES -> {
                val harÅpentManueltAksjonspunkt: Boolean =
                    event.aksjonspunkttilstander
                        .filter { !AksjonspunktDefinisjon.fraKode(it.aksjonspunktKode()).erAutopunkt() }
                        .any { it.status == AksjonspunktStatus.OPPRETTET }
                val harÅpentAutopunkt: Boolean =
                    event.aksjonspunkttilstander
                        .filter { AksjonspunktDefinisjon.fraKode(it.aksjonspunktKode()).erAutopunkt() }
                        .any { it.status == AksjonspunktStatus.OPPRETTET }

                if (event.behandlingSteg == BehandlingStegType.OVERFØRT_NK.kode) {
                    Oppgavestatus.VENTER
                } else if (harÅpentAutopunkt) {
                    Oppgavestatus.VENTER
                } else if (harÅpentManueltAksjonspunkt) {
                    Oppgavestatus.AAPEN
                } else {
                    Oppgavestatus.UAVKLART
                }
            }
        }
    }

    fun utledReservasjonsnøkkel(eventLagret: EventLagret.K9Klage, erTilBeslutter: Boolean): String {
        return utledReservasjonsnøkkel(eventLagret.eventDto, erTilBeslutter)
    }

    fun utledReservasjonsnøkkel(event: K9KlageEventDto, erTilBeslutter: Boolean): String {
        return if (erTilBeslutter) {
            "K9_k_${event.ytelseTypeKode}_${event.aktørId}_beslutter"
        } else {
            "K9_k_${event.ytelseTypeKode}_${event.aktørId}"
        }
    }

    private fun oppgaveSkalHaVentestatus(event: K9KlageEventDto): Boolean {
        // The legacy implementation compared the emitted field key ("avventerSaksbehandler")
        // to "false", so this currently always returns false.
        return false
    }

    private fun erTilBeslutter(event: K9KlageEventDto): Boolean {
        return getåpneAksjonspunkter(event).firstOrNull { ap ->
            ap.aksjonspunktKode.equals(AksjonspunktDefinisjon.FATTER_VEDTAK.kode)
        } != null
    }

    private fun lagFeltverdier(
        event: K9KlageEventDto,
        forrigeOppgave: OppgaveV3?
    ): List<OppgaveFeltverdiDto> {
        val verdier = Feltverdier(K9Oppgavetyper.KLAGE)
        mapEnkeltverdier(event, forrigeOppgave, verdier)

        utledPåklagdBehandlingtype(event, verdier)

        val åpneAksjonspunkter = getåpneAksjonspunkter(event)

        val harAutopunkt = åpneAksjonspunkter.any { aksjonspunktTilstandDto ->
            AUTOPUNKTER.contains(aksjonspunktTilstandDto.aksjonspunktKode)
        }

        val harManueltAksjonspunkt = åpneAksjonspunkter.any { aksjonspunktTilstandDto ->
            MANUELLE_AKSJONSPUNKTER.contains(aksjonspunktTilstandDto.aksjonspunktKode)
        }

        utledAksjonspunkter(event, verdier)
        utledÅpneAksjonspunkter(åpneAksjonspunkter, verdier)
        utledLøsbartAksjonspunkt(event.behandlingSteg, åpneAksjonspunkter, verdier)
        utledUtførteAksjonspunkter(event, verdier)
        utledAvbrutteAksjonspunkter(event, verdier)
        utledFremtidigeAksjonspunkter(event.behandlingSteg, åpneAksjonspunkter, verdier)

        utledTidspunktOversendtKabal(event, verdier)

        utledVenteÅrsakOgFrist(åpneAksjonspunkter, verdier)
        //automatiskBehandletFlagg er defaultet til False p.t.
        utledAvventerSaksbehandler(harManueltAksjonspunkt, harAutopunkt, verdier)
        utledBehandlingsårsaker(event, verdier)

        return verdier.tilDto()
    }

    private fun utledVenteÅrsakOgFrist(
        åpneAksjonspunkter: List<Aksjonspunkttilstand>,
        verdier: Feltverdier
    ) {
        val venteårsaker = åpneAksjonspunkter.filter { aksjonspunktTilstandDto ->
            aksjonspunktTilstandDto.venteårsak != Venteårsak.UDEFINERT &&
                    aksjonspunktTilstandDto.venteårsak != null
        }
        // The legacy predicate emitted fields as a side effect while singleOrNull examined at most two matches.
        if (venteårsaker.isNotEmpty()) {
            val legacyMatches = venteårsaker.take(2)
            verdier.settFlere(
                K9Felter.Ventetid.aktivVenteårsak,
                legacyMatches.map { it.venteårsak.kode.toString() },
            )
            verdier.settFlere(
                K9Felter.Ventetid.aktivVentefrist,
                legacyMatches.map { it.fristTid.toString() },
            )
        }
    }

    private fun getåpneAksjonspunkter(event: K9KlageEventDto) =
        event.aksjonspunkttilstander.filter { aksjonspunkttilstand ->
            aksjonspunkttilstand.status.erÅpentAksjonspunkt()
        }

    private fun utledÅpneAksjonspunkter(
        åpneAksjonspunkter: List<Aksjonspunkttilstand>,
        verdier: Feltverdier
    ) {
        verdier[K9Felter.Aksjonspunkt.aktivtAksjonspunkt] =
            åpneAksjonspunkter.map { KLAGE_PREFIX + it.aksjonspunktKode }
    }

    private fun utledLøsbartAksjonspunkt(
        behandlingSteg: String?,
        åpneAksjonspunkter: List<Aksjonspunkttilstand>,
        verdier: Feltverdier
    ) {
        if (behandlingSteg != null) {
            åpneAksjonspunkter.firstOrNull { åpentAksjonspunkt ->
                val aksjonspunktDefinisjon = AksjonspunktDefinisjon.fraKode(åpentAksjonspunkt.aksjonspunktKode)
                !aksjonspunktDefinisjon.erAutopunkt() && aksjonspunktDefinisjon.behandlingSteg != null && aksjonspunktDefinisjon.behandlingSteg.kode == behandlingSteg
            }?.let {
                verdier[K9Felter.Aksjonspunkt.løsbartAksjonspunkt] = KLAGE_PREFIX + it.aksjonspunktKode
            }
        }
    }

    private fun utledAksjonspunkter(
        event: K9KlageEventDto,
        verdier: Feltverdier
    ) {
        verdier[K9Felter.Aksjonspunkt.aksjonspunkt] =
            event.aksjonspunkttilstander.map { KLAGE_PREFIX + it.aksjonspunktKode }
    }

    private fun utledUtførteAksjonspunkter(
        event: K9KlageEventDto,
        verdier: Feltverdier
    ) {
        verdier[K9Felter.Aksjonspunkt.utførtAksjonspunkt] = event.aksjonspunkttilstander
            .filter { it.status == AksjonspunktStatus.UTFØRT }
            .map { KLAGE_PREFIX + it.aksjonspunktKode }
    }

    private fun utledAvbrutteAksjonspunkter(
        event: K9KlageEventDto,
        verdier: Feltverdier
    ) {
        verdier[K9Felter.Aksjonspunkt.avbruttAksjonspunkt] = event.aksjonspunkttilstander
            .filter { it.status == AksjonspunktStatus.AVBRUTT }
            .map { KLAGE_PREFIX + it.aksjonspunktKode }
    }

    private fun utledFremtidigeAksjonspunkter(
        behandlingSteg: String?,
        åpneAksjonspunkter: List<Aksjonspunkttilstand>,
        verdier: Feltverdier
    ) {
        val fremtidige = åpneAksjonspunkter.filter { åpentAksjonspunkt ->
            val aksjonspunktDefinisjon = AksjonspunktDefinisjon.fraKode(åpentAksjonspunkt.aksjonspunktKode)
            !aksjonspunktDefinisjon.erAutopunkt()
                    && (aksjonspunktDefinisjon.behandlingSteg == null
                    || aksjonspunktDefinisjon.behandlingSteg.kode != behandlingSteg)
        }
        verdier[K9Felter.Aksjonspunkt.fremtidigAksjonspunkt] =
            fremtidige.map { KLAGE_PREFIX + it.aksjonspunktKode }
    }

    // Sjekker også lukkede aksjonspunkter for å få med tidspunktet for oversendelser for historiske klagebehandlinger til dvh
    private fun utledTidspunktOversendtKabal(
        event: K9KlageEventDto,
        verdier: Feltverdier
    ) {

        val oversendtKlageinstansKabalEllerBehandletIK9 = event.aksjonspunkttilstander
            .firstOrNull { apt -> apt.aksjonspunktKode == AksjonspunktDefinisjon.AUTO_OVERFØRT_NK.kode }
            ?: event.aksjonspunkttilstander
                .firstOrNull { apt ->
                    apt.aksjonspunktKode == AksjonspunktDefinisjon.VURDERING_AV_FORMKRAV_KLAGE_KA.kode &&
                            setOf(AksjonspunktStatus.OPPRETTET, AksjonspunktStatus.UTFØRT).contains(apt.status)
                }

        (oversendtKlageinstansKabalEllerBehandletIK9)?.let {
            verdier[K9Felter.Klage.oversendtKlageinstansTidspunkt] = it.opprettetTidspunkt
        }
    }

    private fun mapEnkeltverdier(
        event: K9KlageEventDto,
        forrigeOppgave: OppgaveV3?,
        verdier: Feltverdier
    ) {
        verdier[K9Felter.Saksbehandling.liggerHosBeslutter] = erTilBeslutter(event)
        verdier[K9Felter.Behandling.behandlingUuid] = event.eksternId.toString()
        event.påklagdBehandlingId?.let { verdier[K9Felter.Behandling.påklagdBehandlingUuid] = it.toString() }
        verdier[K9Felter.Sak.aktorId] = event.aktørId
        verdier[K9Felter.Sak.fagsystem] = event.fagsystem.kode
        verdier[K9Felter.Sak.saksnummer] = event.saksnummer
        verdier[K9Felter.Behandling.resultattype] = event.resultatType ?: BehandlingResultatType.IKKE_FASTSATT.kode
        verdier[K9Felter.Sak.ytelsestype] = event.ytelseTypeKode
        verdier[K9Felter.Behandling.behandlingsstatus] = event.behandlingStatus ?: BehandlingStatus.UTREDES.kode
        verdier[K9Felter.Behandling.behandlingssteg] = event.behandlingSteg
        verdier[K9Felter.Behandling.behandlingTypekode] = event.behandlingTypeKode
        verdier[K9Felter.Sak.relatertPartAktorid] = event.relatertPartAktørId?.id
        verdier[K9Felter.Saksbehandling.ansvarligSaksbehandler] =
            event.ansvarligSaksbehandler ?: forrigeOppgave?.hent(K9Felter.Saksbehandling.ansvarligSaksbehandler)
        verdier[K9Felter.Saksbehandling.ansvarligBeslutter] =
            event.ansvarligBeslutter ?: forrigeOppgave?.hent(K9Felter.Saksbehandling.ansvarligBeslutter)
        verdier[K9Felter.Sak.mottattDato] =
            forrigeOppgave?.hent(K9Felter.Sak.mottattDato) ?: event.opprettetBehandling
        verdier[K9Felter.Sak.registrertDato] =
            forrigeOppgave?.hent(K9Felter.Sak.registrertDato) ?: event.opprettetBehandling
        verdier[K9Felter.Sak.vedtaksdato] =
            event.vedtaksdato ?: forrigeOppgave?.hent(K9Felter.Sak.vedtaksdato)
        verdier[K9Felter.Sak.totrinnskontroll] = event.aksjonspunkttilstander.any { state ->
            state.aksjonspunktKode == "5015" && state.status != AksjonspunktStatus.AVBRUTT
        }
        utledTidFørsteGangHosBeslutter(forrigeOppgave, event)?.verdi?.let {
            verdier[K9Felter.Saksbehandling.tidFørsteGangHosBeslutter] = it
        }
        verdier[K9Felter.Behandling.helautomatiskBehandlet] = false //TODO: Påstand - klagesaker er alltid manuelt behandlet?
        event.fagsakPeriode?.fom?.year?.takeIf { it in 2000..2100 }?.let {
            verdier[K9Felter.Sak.fagsakÅr] = it
        }
        event.pleietrengendeAktørId?.let {
            verdier[K9Felter.Sak.pleietrengendeAktorId] = it.id
        }
        verdier.settMedNulltekst(K9Felter.Soknad.utenlandstilsnitt, event.utenlandstilsnitt)
    }

    fun utledPåklagdBehandlingtype(
        event: K9KlageEventDto,
        verdier: Feltverdier
    ) {
        event.påklagdBehandlingType?.let {
            verdier[K9Felter.Behandling.påklagdBehandlingtype] = it.toString()
        }
    }

    @VisibleForTesting
    fun utledTidFørsteGangHosBeslutter(
        forrigeOppgave: OppgaveV3?,
        event: K9KlageEventDto
    ) = (forrigeOppgave?.hent(K9Felter.Saksbehandling.tidFørsteGangHosBeslutter)
        ?: event.eventTid.takeIf { erTilBeslutter(event) }?.toString())?.let {
        OppgaveFeltverdiDto(
            nøkkel = K9Felter.Saksbehandling.tidFørsteGangHosBeslutter.id,
            verdi = it,
        )
    }

    private fun utledAvventerSaksbehandler(
        harManueltAksjonspunkt: Boolean,
        harAutopunkt: Boolean,
        verdier: Feltverdier
    ) {
        verdier[K9Felter.Ventetid.avventerSaksbehandler] = harManueltAksjonspunkt && !harAutopunkt
    }

    private fun utledBehandlingsårsaker(
        event: K9KlageEventDto,
        verdier: Feltverdier
    ) {
        val filtrert = event.behandlingsårsaker?.filterNot { behandlingsårsak ->
            behandlingsårsak == BehandlingÅrsakType.UDEFINERT.kode
        } ?: emptyList()
        verdier[K9Felter.Behandling.behandlingsårsak] = filtrert.map { KLAGE_PREFIX + it }
    }
}
