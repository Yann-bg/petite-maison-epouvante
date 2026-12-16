package fr.epouvante.troc.annonce.api;

import fr.epouvante.troc.annonce.TypeAnnonce;
import fr.epouvante.troc.annonce.api.dto.NouvelleAnnonce;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/** L'erreur est rattachée au champ {@code contrepartie} pour que le formulaire puisse la signaler au bon endroit. */
public class ValidateurContrepartie implements ConstraintValidator<ContrepartieReserveeAuxEchanges, NouvelleAnnonce> {

    @Override
    public boolean isValid(NouvelleAnnonce annonce, ConstraintValidatorContext contexte) {
        boolean valide = annonce.type() != TypeAnnonce.DON || annonce.contrepartie() == null || annonce.contrepartie().isBlank();
        if (!valide) {
            contexte.disableDefaultConstraintViolation();
            contexte.buildConstraintViolationWithTemplate(contexte.getDefaultConstraintMessageTemplate())
                .addPropertyNode("contrepartie")
                .addConstraintViolation();
        }
        return valide;
    }
}
