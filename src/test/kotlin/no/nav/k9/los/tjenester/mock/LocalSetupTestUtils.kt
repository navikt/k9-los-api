package no.nav.k9.los.tjenester.mock

import no.nav.k9.los.oppgavedefinisjon.Oppgavestatus
import no.nav.k9.los.oppgavedefinisjon.omraade.Områder
import no.nav.k9.los.oppgaveuthenting.query.OppgaveQueryService
import no.nav.k9.los.oppgaveuthenting.query.QueryRequest
import no.nav.k9.los.oppgaveuthenting.query.QueryTilgang
import no.nav.k9.los.oppgaveuthenting.query.dto.query.FeltverdiOppgavefilter
import no.nav.k9.los.oppgaveuthenting.query.dto.query.OppgaveQuery
import no.nav.k9.los.oppgaveuthenting.query.mapping.EksternFeltverdiOperator
import no.nav.ung.kodeverk.behandling.BehandlingType

fun OppgaveQueryService.tellOppgaver(område: Områder, vararg behandlingstyper: BehandlingType): Long =
    queryForAntall(
        QueryRequest(
            QueryTilgang.SYSTEM,
            område,
            OppgaveQuery(
                filtere = listOf(
                    FeltverdiOppgavefilter(null, "oppgavestatus", EksternFeltverdiOperator.IN, Oppgavestatus.entries.map { it.kode }),
                    FeltverdiOppgavefilter(område, "behandlingTypekode", EksternFeltverdiOperator.IN, behandlingstyper.map { it.kode }),
                ),
            ),
        )
    )
