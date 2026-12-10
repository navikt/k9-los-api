package no.nav.k9.los.domeneadaptere.avstemming.k9.saksbehandling.systemklient

import no.nav.k9.los.domeneadaptere.avstemming.k9.saksbehandling.Behandlingstilstand
import no.nav.k9.los.infrastruktur.idtoken.IIdToken

interface SakAvstemmingsklient {
    fun hentÅpneBehandlinger(idToken: IIdToken): List<Behandlingstilstand>
}