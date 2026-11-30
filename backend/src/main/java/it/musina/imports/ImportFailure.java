package it.musina.imports;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class ImportFailure extends ResponseStatusException {
    public ImportFailure(String safeMessage) {
        super(HttpStatus.BAD_REQUEST, safeMessage);
    }
}
