package com.msm.core.objects.dataexchange.imports;

import com.msm.core.commons.Utils;

import java.util.List;
import java.util.Optional;

/**
 * The message for the user of an exception of an import row or job: an {@link ImportRowException} as written, else the
 * first message a service's {@link ImportErrorMessageResolver} reads from the exception or one of its causes. Empty
 * when neither applies, so the caller falls back to its own resolution.
 */
public class ImportErrorMessages {

    private final List<ImportErrorMessageResolver> resolvers;

    public ImportErrorMessages(List<ImportErrorMessageResolver> resolvers) {
        this.resolvers = List.copyOf(resolvers);
    }

    public Optional<String> of(Throwable exception) {
        for (Throwable current = exception; current != null; current = current.getCause() == current ? null : current.getCause()) {
            if (current instanceof ImportRowException && Utils.STR.isNotBlank(current.getMessage())) {
                return Optional.of(current.getMessage());
            }
            for (ImportErrorMessageResolver resolver : resolvers) {
                Optional<String> message = resolver.resolve(current).filter(Utils.STR::isNotBlank);
                if (message.isPresent()) {
                    return message;
                }
            }
        }
        return Optional.empty();
    }
}
