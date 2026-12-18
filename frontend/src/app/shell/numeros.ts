/** Numéro de page lu dans l'adresse (à partir de 1) ; toute valeur invalide ramène à la première page. */
export function numeroDePage(valeur: string | undefined): number {
  const numero = Number(valeur);
  return Number.isSafeInteger(numero) && numero >= 1 ? numero : 1;
}
