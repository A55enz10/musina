package it.musina.imports;

import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class ImporterRegistry {
    private final List<BankFileImporter> importers;

    public ImporterRegistry(List<BankFileImporter> importers) {
        this.importers = List.copyOf(importers);
        if (importers.stream().map(i -> i.descriptor().id()).distinct().count() != importers.size())
            throw new IllegalStateException("Identificativi importer duplicati");
    }

    public List<ImportModels.ImporterView> descriptors() {
        return importers.stream().map(BankFileImporter::descriptor).toList();
    }

    public BankFileImporter require(String id) {
        return importers.stream()
                .filter(i -> i.descriptor().id().equals(id))
                .findFirst()
                .orElseThrow(() -> new ImportFailure("Tracciato non supportato"));
    }
}
