package no.nav.k9.los.infrastruktur.abac.tilganger

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import no.nav.sif.abac.kontrakt.abac.AbacFagsakYtelseType
import java.time.LocalDateTime

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class InnloggetAnsattUngV2Dto(
    val brukernavn: String,
    val navn: String,
    val kanVeiledeUngdomsprogramytelse: Boolean,
    val kanVeiledeAktivitetspenger: Boolean,
    val kanDrifte: Boolean,
    val erUngdomsprogramveileder: Boolean,
    val kanBehandleKode6: Boolean,
    val kanBehandleKode7: Boolean,
    val kanBehandleKodeEgenAnsatt: Boolean,
    val funksjonellTid: LocalDateTime?,
    val skalViseDetaljerteFeilmeldinger: Boolean,
    val ungdomsprogramytelseSaksbehandlerTilgang: SaksbehandlerTilgangDto,
    val aktivitetspengerDel1SaksbehandlerTilgang: SaksbehandlerTilgangDto,
    val aktivitetspengerDel2SaksbehandlerTilgang: SaksbehandlerTilgangDto,
    val aktuelleYtelser: Set<AbacFagsakYtelseType>,
    val kanOppgavestyreAktivitetspenger: Boolean,
    val kanOppgavestyreUngdomsprogramytelse: Boolean,
) {
    fun tilAktivitetspengerTilganger(): Tilganger {
        val kanSaksbehandle = aktivitetspengerDel1SaksbehandlerTilgang.kanSaksbehandle ||
            aktivitetspengerDel2SaksbehandlerTilgang.kanSaksbehandle
        return Tilganger(
            basis = kanVeiledeAktivitetspenger || kanSaksbehandle,
            kode6 = kanBehandleKode6,
            oppgavestyring = kanOppgavestyreAktivitetspenger,
            reservering = kanSaksbehandle,
            drift = kanDrifte,
        )
    }

    fun tilUngdomsprogramytelseTilganger() = Tilganger(
        basis = kanVeiledeUngdomsprogramytelse || ungdomsprogramytelseSaksbehandlerTilgang.kanSaksbehandle,
        kode6 = kanBehandleKode6,
        oppgavestyring = kanOppgavestyreUngdomsprogramytelse,
        reservering = ungdomsprogramytelseSaksbehandlerTilgang.kanSaksbehandle,
        drift = kanDrifte,
    )
}
