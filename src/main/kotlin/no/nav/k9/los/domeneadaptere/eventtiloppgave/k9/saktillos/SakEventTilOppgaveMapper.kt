package no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.saktillos

import no.nav.k9.kodeverk.behandling.*
import no.nav.k9.kodeverk.behandling.aksjonspunkt.AksjonspunktDefinisjon
import no.nav.k9.kodeverk.behandling.aksjonspunkt.AksjonspunktStatus
import no.nav.k9.kodeverk.behandling.aksjonspunkt.Ventekategori
import no.nav.k9.kodeverk.behandling.aksjonspunkt.Venteårsak
import no.nav.k9.kodeverk.produksjonsstyring.MerknadType
import no.nav.k9.los.domeneadaptere.eventlager.EventLagret
import no.nav.k9.los.domeneadaptere.eventlager.Fagsystem
import no.nav.k9.los.domeneadaptere.eventmottak.k9.sak.K9SakEventDto
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.kodeverk.K9Oppgavetypenavn
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.oppgavedefinisjon.K9Felter
import no.nav.k9.los.domeneadaptere.eventtiloppgave.k9.oppgavedefinisjon.K9Oppgavetyper
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.typesikker.Feltverdier
import no.nav.k9.los.oppgavedefinisjon.typesikker.hent
import no.nav.k9.los.oppgavemottak.*
import no.nav.k9.sak.kontrakt.aksjonspunkt.AksjonspunktTilstandDto
import org.jetbrains.annotations.VisibleForTesting
import java.time.temporal.ChronoUnit

object SakEventTilOppgaveMapper {
    fun lagOppgaveDto(
        eventLagret: EventLagret.K9Sak,
        forrigeOppgave: OppgaveV3?,
        eventnummer: Int
    ): NyOppgaveVersjonInnsending {
        if (eventLagret.fagsystem != Fagsystem.K9SAK) {
            throw IllegalArgumentException("Fagsystem er ikke SAK")
        }
        val event = eventLagret.eventDto
        var oppgaveDto = OppgaveDto(
            eksternId = event.eksternId.toString(),
            eksternVersjon = event.eventTid.toString(),
            type = K9Oppgavetypenavn.SAK,
            status = utledOppgavestatus(event),
            endretTidspunkt = event.eventTid,
            reservasjonsnøkkel = utledReservasjonsnøkkel(event, erTilBeslutter(event)),
            feltverdier = lagFeltverdier(event, forrigeOppgave)
        )

        oppgaveDto = ryddOppObsoleteYtelse(event, oppgaveDto)

        if (eventLagret.erVaskeevent) {
            return VaskOppgaveversjon(
                dto = oppgaveDto,
                eventNummer = eventnummer
            )
        } else {
            return NyOppgaveversjon(oppgaveDto)
        }
    }

    /**
     * Behandlinger på OBSOLETE ytelsestype skal alltid lukkes som feilopprettet.
     * Resultatfeil fra 2020 (AVSLU + IKKE_FASTSATT) rettes opp av EventBeriker før mapping.
     */
    @VisibleForTesting
    internal fun ryddOppObsoleteYtelse(
        event: K9SakEventDto,
        oppgaveDto: OppgaveDto,
    ): OppgaveDto {
        if (event.ytelseTypeKode != FagsakYtelseType.OBSOLETE.kode) {
            return oppgaveDto
        }
        return oppgaveDto.copy(status = Oppgavestatus.LUKKET).erstattFeltverdi(
            OppgaveFeltverdiDto(
                "resultattype", BehandlingResultatType.HENLAGT_FEILOPPRETTET.kode
            )
        )
    }

    fun lagOppgaveDto(event: K9SakEventDto, forrigeOppgave: OppgaveV3?) =
        OppgaveDto(
            eksternId = event.eksternId.toString(),
            eksternVersjon = event.eventTid.toString(),
            type = K9Oppgavetypenavn.SAK,
            status = utledOppgavestatus(event),
            endretTidspunkt = event.eventTid,
            reservasjonsnøkkel = utledReservasjonsnøkkel(event, erTilBeslutter(event)),
            feltverdier = lagFeltverdier(event, forrigeOppgave)
        )

    fun utledOppgavestatus(event: K9SakEventDto): Oppgavestatus {
        if (event.behandlingStatus == null) {
            return Oppgavestatus.UAVKLART
        }
        return when (BehandlingStatus.fraKode(event.behandlingStatus!!)) {
            BehandlingStatus.OPPRETTET -> Oppgavestatus.UAVKLART
            BehandlingStatus.AVSLUTTET -> Oppgavestatus.LUKKET
            BehandlingStatus.FATTER_VEDTAK, BehandlingStatus.IVERKSETTER_VEDTAK, BehandlingStatus.UTREDES -> {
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
        }
    }

    fun utledReservasjonsnøkkel(eventLagret: EventLagret.K9Sak, erTilBeslutter: Boolean): String {
        return utledReservasjonsnøkkel(eventLagret.eventDto, erTilBeslutter)
    }

    fun utledReservasjonsnøkkel(eventDto: K9SakEventDto, erTilBeslutter: Boolean): String {
        return when (FagsakYtelseType.fraKode(eventDto.ytelseTypeKode)) {
            FagsakYtelseType.PLEIEPENGER_SYKT_BARN,
            FagsakYtelseType.PLEIEPENGER_NÆRSTÅENDE,
            FagsakYtelseType.OMSORGSPENGER_KS,
            FagsakYtelseType.OMSORGSPENGER_AO,
            FagsakYtelseType.OPPLÆRINGSPENGER -> lagNøkkelPleietrengendeAktør(eventDto, erTilBeslutter)

            else -> lagNøkkelAktør(eventDto, erTilBeslutter)
        }
    }

    private fun lagNøkkelPleietrengendeAktør(event: K9SakEventDto, tilBeslutter: Boolean): String {
        return if (tilBeslutter)
            "K9_b_${event.ytelseTypeKode}_${event.pleietrengendeAktørId}_beslutter"
        else {
            "K9_b_${event.ytelseTypeKode}_${event.pleietrengendeAktørId}"
        }
    }

    private fun lagNøkkelAktør(event: K9SakEventDto, tilBeslutter: Boolean): String {
        return if (tilBeslutter) {
            "K9_b_${event.ytelseTypeKode}_${event.aktørId}_beslutter"
        } else {
            "K9_b_${event.ytelseTypeKode}_${event.aktørId}"
        }
    }

    private fun erTilBeslutter(event: K9SakEventDto): Boolean {
        return getåpneAksjonspunkter(event).firstOrNull { ap ->
            ap.aksjonspunktKode.equals(AksjonspunktDefinisjon.FATTER_VEDTAK.kode)
        } != null
    }

    private fun oppgaveSkalHaVentestatus(event: K9SakEventDto): Boolean {
        val åpneAksjonspunkter = getåpneAksjonspunkter(event)

        val ventetype = utledVentetype(event.behandlingSteg, event.behandlingStatus, åpneAksjonspunkter)
        return ventetype != Ventekategori.AVVENTER_SAKSBEHANDLER
    }

    private fun lagFeltverdier(
        event: K9SakEventDto,
        forrigeOppgave: OppgaveV3?
    ): List<OppgaveFeltverdiDto> {
        val verdier = Feltverdier(K9Oppgavetyper.SAK)
        mapEnkeltverdier(event, forrigeOppgave, verdier)

        val åpneAksjonspunkter = getåpneAksjonspunkter(event)

        utledAksjonspunkter(event, verdier)
        utledÅpneAksjonspunkter(event.behandlingSteg, åpneAksjonspunkter, verdier)
        utledUtførteAksjonspunkter(event, verdier)
        utledAvbrutteAksjonspunkter(event, verdier)
        utledFremtidigeAksjonspunkter(event.behandlingSteg, åpneAksjonspunkter, verdier)
        utledVenteÅrsakOgFrist(åpneAksjonspunkter, verdier)
        utledAutomatiskBehandletFlagg(verdier, event)
        utledSøknadsårsaker(event, verdier)
        utledBehandlingsårsaker(event, verdier)
        utledRelevanteSøknadsperioder(event, verdier)
        val ventekategori = utledVentetype(event.behandlingSteg, event.behandlingStatus, åpneAksjonspunkter)
        when (ventekategori) {
            null,
            Ventekategori.AVVENTER_SØKER,
            Ventekategori.AVVENTER_ARBEIDSGIVER,
            Ventekategori.AVVENTER_SAKSBEHANDLER,
            Ventekategori.AVVENTER_TEKNISK_FEIL,
            Ventekategori.AVVENTER_ANNET,
            Ventekategori.AVVENTER_ANNET_IKKE_SAKSBEHANDLINGSTID -> Unit
            else -> throw IllegalArgumentException("Ukjent ventekategori: $ventekategori")
        }
        verdier[K9Felter.Ventetid.avventerSøker] = ventekategori == Ventekategori.AVVENTER_SØKER
        verdier[K9Felter.Ventetid.avventerArbeidsgiver] = ventekategori == Ventekategori.AVVENTER_ARBEIDSGIVER
        verdier[K9Felter.Ventetid.avventerSaksbehandler] = ventekategori == Ventekategori.AVVENTER_SAKSBEHANDLER
        verdier[K9Felter.Ventetid.avventerTekniskFeil] = ventekategori == Ventekategori.AVVENTER_TEKNISK_FEIL
        verdier[K9Felter.Ventetid.avventerAnnet] = ventekategori == Ventekategori.AVVENTER_ANNET
        verdier[K9Felter.Ventetid.avventerAnnetIkkeSaksbehandlingstid] =
            ventekategori == Ventekategori.AVVENTER_ANNET_IKKE_SAKSBEHANDLINGSTID

        return verdier.tilDto()
    }

    private fun getåpneAksjonspunkter(event: K9SakEventDto) =
        event.aksjonspunktTilstander.filter { aksjonspunktTilstand ->
            aksjonspunktTilstand.status.erÅpentAksjonspunkt()
        }

    private fun mapEnkeltverdier(
        event: K9SakEventDto,
        forrigeOppgave: OppgaveV3?,
        verdier: Feltverdier
    ) {
        verdier[K9Felter.Saksbehandling.liggerHosBeslutter] = erTilBeslutter(event)
        verdier[K9Felter.Behandling.behandlingUuid] = event.eksternId.toString()
        verdier[K9Felter.Behandling.historisk] = event.fagsakStatus == FagsakStatus.HISTORISK
        verdier[K9Felter.Sak.aktorId] = event.aktørId
        verdier[K9Felter.Sak.fagsystem] = event.fagsystem.kode
        verdier[K9Felter.Sak.saksnummer] = event.saksnummer
        verdier[K9Felter.Behandling.resultattype] = event.resultatType ?: BehandlingResultatType.IKKE_FASTSATT.kode
        verdier[K9Felter.Sak.ytelsestype] = event.ytelseTypeKode
        verdier[K9Felter.Behandling.behandlingsstatus] = event.behandlingStatus ?: BehandlingStatus.UTREDES.kode
        verdier[K9Felter.Behandling.behandlingssteg] = event.behandlingSteg
        verdier[K9Felter.Saksbehandling.behandlendeEnhet] = event.behandlendeEnhet
        verdier[K9Felter.Behandling.behandlingTypekode] = event.behandlingTypeKode
        verdier[K9Felter.Sak.relatertPartAktorid] = event.relatertPartAktørId
        verdier[K9Felter.Sak.pleietrengendeAktorId] = event.pleietrengendeAktørId
        verdier[K9Felter.Saksbehandling.ansvarligBeslutter] =
            event.ansvarligBeslutterForTotrinn ?: forrigeOppgave?.hent(K9Felter.Saksbehandling.ansvarligBeslutter)
        utledTidFørsteGangHosBeslutter(forrigeOppgave, event)?.verdi?.let {
            verdier[K9Felter.Saksbehandling.tidFørsteGangHosBeslutter] = it
        }
        verdier[K9Felter.Saksbehandling.ansvarligSaksbehandler] = event.ansvarligSaksbehandlerForTotrinn
            ?: event.ansvarligSaksbehandlerIdent
            ?: forrigeOppgave?.hent(K9Felter.Saksbehandling.ansvarligSaksbehandler)

        // The legacy event path truncates only incoming values to seconds; historical values remain unchanged.
        verdier[K9Felter.Sak.mottattDato] =
            event.eldsteDatoMedEndringFraSøker?.truncatedTo(ChronoUnit.SECONDS)
                ?: forrigeOppgave?.hent(K9Felter.Sak.mottattDato)
                ?: forrigeOppgave?.hent(K9Felter.Sak.registrertDato)
                ?: event.opprettetBehandling.truncatedTo(ChronoUnit.SECONDS)
        verdier[K9Felter.Sak.registrertDato] = forrigeOppgave?.hent(K9Felter.Sak.registrertDato)
            ?: event.opprettetBehandling.truncatedTo(ChronoUnit.SECONDS)
        verdier[K9Felter.Sak.vedtaksdato] =
            event.vedtaksdato ?: forrigeOppgave?.hent(K9Felter.Sak.vedtaksdato)
        event.nyeKrav?.let { verdier[K9Felter.Soknad.nyeKrav] = it }
        event.kunNyePerioder?.let { verdier[K9Felter.Soknad.bareNyeKrav] = it }
        event.fraEndringsdialog?.let {
            verdier[K9Felter.Soknad.fraEndringsdialog] =
                forrigeOppgave?.hent(K9Felter.Soknad.fraEndringsdialog) ?: it
        }
        event.relevanteSøknadsperioder?.let {
            verdier[K9Felter.Soknad.antallOmsøkteDager] = it.sumOf { periode ->
                ChronoUnit.DAYS.between(periode.fom, periode.tom) + 1
            }
        }
        verdier[K9Felter.Sak.totrinnskontroll] = event.aksjonspunktTilstander.any { state ->
            state.aksjonspunktKode == "5015" && state.status != AksjonspunktStatus.AVBRUTT
        }
        verdier[K9Felter.Soknad.utenlandstilsnitt] = event.merknader.contains(MerknadType.UTENLANDSSAK)
        verdier[K9Felter.Soknad.direkteutbetaling] = event.merknader.contains(MerknadType.DIREKTEUTBETALING)
        if (event.merknader.contains(MerknadType.HASTESAK)) {
            verdier[K9Felter.Soknad.hastesak] = true
        }
        event.fagsakPeriode?.fom?.year?.takeIf { it in 2000..2100 }?.let {
            verdier[K9Felter.Sak.fagsakÅr] = it
        }
    }

    @VisibleForTesting
    fun utledTidFørsteGangHosBeslutter(
        forrigeOppgave: OppgaveV3?,
        event: K9SakEventDto
    ) = (forrigeOppgave?.hent(K9Felter.Saksbehandling.tidFørsteGangHosBeslutter)
        ?: event.eventTid.takeIf { erTilBeslutter(event) }?.toString())?.let {
        OppgaveFeltverdiDto(
            nøkkel = K9Felter.Saksbehandling.tidFørsteGangHosBeslutter.id,
            verdi = it,
        )
    }

    internal fun utledVentetype(
        behandlingSteg: String?,
        behandlingStatus: String?,
        åpneAksjonspunkter: List<AksjonspunktTilstandDto>
    ): Ventekategori? {
        if (behandlingStatus == BehandlingStatus.AVSLUTTET.kode) {
            return null
        }

        if (åpneAksjonspunkter.isEmpty()) {
            return Ventekategori.AVVENTER_ANNET
        }

        val førsteAPMedFristOgVenteårsak = åpneAksjonspunkter
            .filter { aksjonspunktTilstandDto -> aksjonspunktTilstandDto.fristTid != null && aksjonspunktTilstandDto.venteårsak != null }
            .minByOrNull { aksjonspunktTilstandDto -> aksjonspunktTilstandDto.fristTid }

        if (førsteAPMedFristOgVenteårsak != null) {
            return førsteAPMedFristOgVenteårsak.venteårsak.ventekategori
        }

        val autopunkter = åpneAksjonspunkter.filter { åpentAksjonspunkt ->
            val aksjonspunktDefinisjon = AksjonspunktDefinisjon.fraKode(åpentAksjonspunkt.aksjonspunktKode)
            aksjonspunktDefinisjon.erAutopunkt()
        }

        val ventekategorierPrioritert = listOf(
            Ventekategori.AVVENTER_TEKNISK_FEIL,
            Ventekategori.AVVENTER_SAKSBEHANDLER,
            Ventekategori.AVVENTER_ANNET,
            Ventekategori.AVVENTER_ARBEIDSGIVER,
            Ventekategori.AVVENTER_SØKER,
            Ventekategori.AVVENTER_ANNET_IKKE_SAKSBEHANDLINGSTID
        )

        // Prioriter autopunkter fremfor andre aksjonspunkter
        ventekategorierPrioritert.forEach { ventekategori ->
            if (apInneholder(autopunkter, ventekategori)) {
                return ventekategori
            }
        }

        val løsbareManuelleAksjonspunkter = åpneAksjonspunkter.filter { åpentAksjonspunkt ->
            val aksjonspunktDefinisjon = AksjonspunktDefinisjon.fraKode(åpentAksjonspunkt.aksjonspunktKode)
            aksjonspunktDefinisjon.behandlingSteg != null && aksjonspunktDefinisjon.behandlingSteg.kode == behandlingSteg
        }
        ventekategorierPrioritert.forEach { ventekategori ->
            if (apInneholder(løsbareManuelleAksjonspunkter, ventekategori)) {
                return ventekategori
            }
        }

        return Ventekategori.AVVENTER_ANNET
    }

    private fun apInneholder(
        løsbareAksjonspunkt: List<AksjonspunktTilstandDto>,
        ventekategori: Ventekategori
    ): Boolean {
        return løsbareAksjonspunkt.firstOrNull { aksjonspunktTilstandDto ->
            AksjonspunktDefinisjon.fraKode(aksjonspunktTilstandDto.aksjonspunktKode).defaultVentekategori == ventekategori
        } != null
    }

    private fun utledAutomatiskBehandletFlagg(
        verdier: Feltverdier,
        event: K9SakEventDto
    ) {
        val harUtførtManueltAksjonspunkt =
            event.aksjonspunktTilstander
                .filter { it.status() == AksjonspunktStatus.UTFØRT }
                .map { AksjonspunktDefinisjon.fraKode(it.aksjonspunktKode) }
                .any { !it.erAutopunkt() }

        verdier[K9Felter.Behandling.helautomatiskBehandlet] = !harUtførtManueltAksjonspunkt
    }

    private fun utledÅpneAksjonspunkter(
        behandlingSteg: String?,
        åpneAksjonspunkter: List<AksjonspunktTilstandDto>,
        verdier: Feltverdier
    ) {
        verdier[K9Felter.Aksjonspunkt.aktivtAksjonspunkt] = åpneAksjonspunkter.map { it.aksjonspunktKode }
        if (behandlingSteg != null) {
            åpneAksjonspunkter.firstOrNull { åpentAksjonspunkt ->
                val aksjonspunktDefinisjon = AksjonspunktDefinisjon.fraKode(åpentAksjonspunkt.aksjonspunktKode)
                !aksjonspunktDefinisjon.erAutopunkt() && aksjonspunktDefinisjon.behandlingSteg != null &&
                    aksjonspunktDefinisjon.behandlingSteg.kode == behandlingSteg
            }?.let {
                verdier[K9Felter.Aksjonspunkt.løsbartAksjonspunkt] = it.aksjonspunktKode
            }
        }
    }

    private fun utledVenteÅrsakOgFrist(
        åpneAksjonspunkter: List<AksjonspunktTilstandDto>,
        verdier: Feltverdier
    ) {
        if (åpneAksjonspunkter.isNotEmpty()) {
            åpneAksjonspunkter
                .filter { aksjonspunktTilstandDto ->
                    (aksjonspunktTilstandDto.venteårsak != Venteårsak.UDEFINERT &&
                            aksjonspunktTilstandDto.venteårsak != null)
                            && aksjonspunktTilstandDto.status == AksjonspunktStatus.OPPRETTET
                }
                .singleOrNull()?.let { aksjonspunktTilstandDto ->
                    verdier[K9Felter.Ventetid.aktivVenteårsak] = aksjonspunktTilstandDto.venteårsak.kode.toString()
                    verdier[K9Felter.Ventetid.aktivVentefrist] = aksjonspunktTilstandDto.fristTid.toString()
                }
        }
    }

    private fun utledSøknadsårsaker(
        event: K9SakEventDto,
        verdier: Feltverdier
    ) {
        verdier[K9Felter.Soknad.søknadsårsak] = event.søknadsårsaker
    }

    private fun utledBehandlingsårsaker(
        event: K9SakEventDto,
        verdier: Feltverdier
    ) {
        val filtrert = event.behandlingsårsaker.filterNot { behandlingsårsak ->
            behandlingsårsak == BehandlingÅrsakType.UDEFINERT.toString()
        }
        verdier[K9Felter.Behandling.behandlingsårsak] = filtrert
    }

    private fun utledAksjonspunkter(
        event: K9SakEventDto,
        verdier: Feltverdier
    ) {
        verdier[K9Felter.Aksjonspunkt.aksjonspunkt] = event.aksjonspunktTilstander.map { it.aksjonspunktKode }
    }

    private fun utledRelevanteSøknadsperioder(
        event: K9SakEventDto,
        verdier: Feltverdier
    ) {
        verdier[K9Felter.Soknad.relevanteSøknadsperioder] = event.relevanteSøknadsperioder.orEmpty()
    }

    private fun utledUtførteAksjonspunkter(
        event: K9SakEventDto,
        verdier: Feltverdier
    ) {
        verdier[K9Felter.Aksjonspunkt.utførtAksjonspunkt] = event.aksjonspunktTilstander
            .filter { it.status == AksjonspunktStatus.UTFØRT }
            .map { it.aksjonspunktKode }
    }

    private fun utledAvbrutteAksjonspunkter(
        event: K9SakEventDto,
        verdier: Feltverdier
    ) {
        verdier[K9Felter.Aksjonspunkt.avbruttAksjonspunkt] = event.aksjonspunktTilstander
            .filter { it.status == AksjonspunktStatus.AVBRUTT }
            .map { it.aksjonspunktKode }
    }

    private fun utledFremtidigeAksjonspunkter(
        behandlingSteg: String?,
        åpneAksjonspunkter: List<AksjonspunktTilstandDto>,
        verdier: Feltverdier
    ) {
        val fremtidige = åpneAksjonspunkter.filter { åpentAksjonspunkt ->
            val aksjonspunktDefinisjon = AksjonspunktDefinisjon.fraKode(åpentAksjonspunkt.aksjonspunktKode)
            !aksjonspunktDefinisjon.erAutopunkt()
                    && (aksjonspunktDefinisjon.behandlingSteg == null
                    || aksjonspunktDefinisjon.behandlingSteg.kode != behandlingSteg)
        }
        verdier[K9Felter.Aksjonspunkt.fremtidigAksjonspunkt] = fremtidige.map { it.aksjonspunktKode }
    }
}
