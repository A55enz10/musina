package it.musina.imports;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Completa una sola volta la classificazione salvata dei movimenti precedenti a V12 e allinea le anteprime aperte alle
 * categorie di sistema. Idempotente: le scelte manuali restano invariate e un nuovo avvio non trova lavoro.
 */
@Component
class ClassificationBackfill implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(ClassificationBackfill.class);
    private final JdbcClient jdbc;
    private final ClassificationService classification;
    private final TransactionTemplate transactions;

    ClassificationBackfill(JdbcClient jdbc, ClassificationService classification, TransactionTemplate transactions) {
        this.jdbc = jdbc;
        this.classification = classification;
        this.transactions = transactions;
    }

    @Override
    public void run(ApplicationArguments args) {
        var families = jdbc.sql("""
                SELECT family_id FROM movements WHERE classification_version IS NULL
                UNION SELECT family_id FROM import_batches WHERE status='PREVIEW'
                """).query(UUID.class).list();
        for (UUID family : families) backfill(family);
        if (!families.isEmpty()) log.info("Classificazione allineata per {} famiglie", families.size());
    }

    void backfill(UUID family) {
        transactions.executeWithoutResult(status -> {
            jdbc.sql("SELECT id FROM families WHERE id=:f FOR UPDATE")
                    .param("f", family)
                    .query(UUID.class)
                    .single();
            if (classification.completeSources(family) > 0) classification.reclassifyFamily(family, null);
            else classification.reclassifyPreview(family, null, null);
        });
    }
}
