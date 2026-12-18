package fr.epouvante.troc.annonce;

/**
 * Cycle de vie d'une annonce :
 * <pre>
 *   A_VERIFIER ──► PUBLIEE ──► RETIREE (auteur)
 *        └──────► REFUSEE (modérateur)
 * </pre>
 * Seules les annonces {@code PUBLIEE} sont visibles du public.
 */
public enum StatutAnnonce {
    A_VERIFIER,
    PUBLIEE,
    REFUSEE,
    RETIREE
}
