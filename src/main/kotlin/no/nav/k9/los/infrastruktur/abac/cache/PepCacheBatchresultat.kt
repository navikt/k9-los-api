package no.nav.k9.los.infrastruktur.abac.cache

data class PepCacheBatchresultat(
    /** Antall oppgaver fra starten av batchen som er forsøkt, enten lagret eller feilet. */
    val antallBehandlet: Int,
    /** Oppgaver som ble lagret. Oppgaver som er endret av andre mens batchen kjørte, er verken lagret eller feilet. */
    val lagret: List<String>,
    val feilet: List<String>,
    /** True når batchen stoppet fordi for mange kall mot sif-abac-pdp feilet på rad. */
    val avbrutt: Boolean,
    /** False når en annen appversjon har tatt over. Da er ingenting lagret. */
    val appversjonAktiv: Boolean,
) {
    companion object {
        val TOM = PepCacheBatchresultat(0, emptyList(), emptyList(), avbrutt = false, appversjonAktiv = true)
    }
}
