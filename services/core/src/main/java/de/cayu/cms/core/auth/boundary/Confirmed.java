package de.cayu.cms.core.auth.boundary;

import jakarta.ws.rs.NameBinding;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The action needs a fresh passkey confirmation (see {@code PasskeyConfirmation}); without one the admin gets 403
 * {@code auth.confirmRequired}, asks for the passkey and sends the request again.
 */
@NameBinding
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
public @interface Confirmed {
}
