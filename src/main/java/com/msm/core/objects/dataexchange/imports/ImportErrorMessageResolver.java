package com.msm.core.objects.dataexchange.imports;

import java.util.Optional;

/**
 * A service bean that reads the message for the user out of its own exceptions (for example the messages of its
 * error details), for the import error file and the failure message of an import job. Empty: the lib resolves the
 * message as before (since 2.8.2).
 */
public interface ImportErrorMessageResolver {

    Optional<String> resolve(Throwable exception);
}
