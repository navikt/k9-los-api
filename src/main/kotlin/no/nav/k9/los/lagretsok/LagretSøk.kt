package no.nav.k9.los.lagretsok

import no.nav.k9.los.kodeverk.PersonBeskyttelseType
import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgaveuthenting.query.dto.query.FeltverdiOppgavefilter
import no.nav.k9.los.oppgaveuthenting.query.dto.query.OppgaveQuery
import no.nav.k9.los.oppgaveuthenting.query.mapping.EksternFeltverdiOperator
import no.nav.k9.los.saksbehandleradmin.Saksbehandler
import java.time.LocalDateTime

class LagretSøk private constructor(
    val id: Long?,
    val lagetAv: Long,
    val område: Områder,
    versjon: Long,
    tittel: String,
    beskrivelse: String,
    sistEndret: LocalDateTime,
    query: OppgaveQuery
) {
    var versjon: Long = versjon
        private set

    var tittel: String = tittel
        private set

    var beskrivelse: String = beskrivelse
        private set

    var query: OppgaveQuery = query
        private set

    var sistEndret: LocalDateTime = sistEndret
        private set

    fun endre(endreLagretSøk: EndreLagretSøkRequest, saksbehandler: Saksbehandler) {
        if (saksbehandler.id != lagetAv) {
            throw IllegalStateException("Kan ikke endre lagret søk som ikke er opprettet av seg selv")
        }
        if (endreLagretSøk.versjon != versjon) {
            throw IllegalStateException("Kan ikke endre lagret søk med feil versjon.")
        }
        versjon += 1
        tittel = endreLagretSøk.tittel
        beskrivelse = endreLagretSøk.beskrivelse
        query = endreLagretSøk.query
        sistEndret = LocalDateTime.now()
    }

    fun sjekkOmKanSlette(saksbehandler: Saksbehandler) {
        if (saksbehandler.id != lagetAv) {
            throw IllegalStateException("Kan ikke slette lagret søk som ikke er opprettet av seg selv")
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LagretSøk) return false

        // Hvis begge har id, sammenlign på id
        if (id != null && other.id != null) {
            return id == other.id
        }

        // Hvis en har id og den andre ikke, er de ikke like
        if (id != null || other.id != null) {
            return false
        }

        // Hvis ingen har id, bruk object identity
        return false
    }

    override fun hashCode(): Int {
        return id?.hashCode() ?: System.identityHashCode(this)
    }

    fun kopier(tittel: String, saksbehandler: Saksbehandler): LagretSøk {
        return LagretSøk(
            id = null,
            lagetAv = saksbehandler.id,
            område = this.område,
            versjon = 1,
            tittel = tittel,
            beskrivelse = "",
            sistEndret = LocalDateTime.now(),
            query = this.query
        )
    }

    companion object {
        fun defaultQuery(område: Områder, kode6: Boolean): OppgaveQuery {
            return when (område) {
                Områder.K9 -> OppgaveQuery(
                    filtere = listOf(
                        FeltverdiOppgavefilter(
                            område = null,
                            kode = "oppgavestatus",
                            operator = EksternFeltverdiOperator.IN,
                            verdi = listOf(Oppgavestatus.AAPEN.kode, Oppgavestatus.VENTER.kode)
                        ),
                        FeltverdiOppgavefilter(
                            område = null,
                            kode = "personbeskyttelse",
                            operator = if (kode6) EksternFeltverdiOperator.IN else EksternFeltverdiOperator.NOT_IN,
                            verdi = if (kode6) listOf(PersonBeskyttelseType.KODE6.kode) else listOf(
                                PersonBeskyttelseType.KODE7.kode,
                                PersonBeskyttelseType.EGEN_ANSATT.kode
                            ),
                        ),
                        FeltverdiOppgavefilter(
                            område = Områder.K9,
                            kode = "ytelsestype",
                            operator = EksternFeltverdiOperator.IN,
                            verdi = emptyList()
                        )
                    ),
                    order = emptyList()
                )

                Områder.AKTIVITETSPENGER -> OppgaveQuery(
                    filtere = listOf(
                        FeltverdiOppgavefilter(
                            område = null,
                            kode = "oppgavestatus",
                            operator = EksternFeltverdiOperator.IN,
                            verdi = listOf(Oppgavestatus.AAPEN.kode, Oppgavestatus.VENTER.kode)
                        ),
                        FeltverdiOppgavefilter(
                            område = null,
                            kode = "personbeskyttelse",
                            operator = if (kode6) EksternFeltverdiOperator.IN else EksternFeltverdiOperator.NOT_IN,
                            verdi = if (kode6) listOf(PersonBeskyttelseType.KODE6.kode) else listOf(
                                PersonBeskyttelseType.KODE7.kode,
                                PersonBeskyttelseType.EGEN_ANSATT.kode
                            ),
                        ),
                    ),
                    order = emptyList()
                )

                Områder.UNGDOMSPROGRAMYTELSEN -> throw IllegalArgumentException("Ungdomsprogramytelsen er p.t. kun for statistikkrapportering")
            }
        }

        // For nye søk som ikke er lagret ennå
        fun nyttSøk(
            område: Områder,
            saksbehandler: Saksbehandler,
            nyttLagretSøk: NyttLagretSøkRequest,
        ): LagretSøk {
            return LagretSøk(
                id = null,
                lagetAv = saksbehandler.id,
                område = område,
                versjon = 1,
                tittel = nyttLagretSøk.tittel,
                beskrivelse = "",
                sistEndret = LocalDateTime.now(),
                query = nyttLagretSøk.query,
            )
        }

        // For å konstruere fra database, eller i tester
        fun fraEksisterende(
            id: Long,
            lagetAv: Long,
            område: Områder,
            versjon: Long,
            tittel: String,
            beskrivelse: String,
            sistEndret: LocalDateTime,
            query: OppgaveQuery = OppgaveQuery()
        ): LagretSøk {
            return LagretSøk(id, lagetAv, område, versjon, tittel, beskrivelse, sistEndret, query)
        }
    }
}
