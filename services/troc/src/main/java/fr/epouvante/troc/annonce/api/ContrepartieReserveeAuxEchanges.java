package fr.epouvante.troc.annonce.api;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

/** Règle métier : seule une annonce d'échange précise une contrepartie ; un don n'en demande pas. */
@Documented
@Constraint(validatedBy = ValidateurContrepartie.class)
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface ContrepartieReserveeAuxEchanges {

    String message() default "réservée aux échanges";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
