package it.musina.imports;

import static it.musina.imports.ImportModels.*;

import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.time.LocalDate;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class MpsQifImporter implements BankFileImporter {
    @Override
    public ImporterView descriptor() {
        return new ImporterView("mps-qif-bank-v1", "MPS — QIF Bank italiano", "1", "qif", List.of(DateKind.OPERATION));
    }

    @Override
    public List<ParsedRow> analyze(byte[] bytes) {
        if (bytes.length == 0 || bytes.length > MpsXlsxSupport.MAX_FILE)
            throw new ImportFailure("File vuoto o oltre il limite di 5 MiB");
        String text;
        try {
            text = StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException ex) {
            throw new ImportFailure("Il QIF richiede codifica UTF-8");
        }
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        String[] lines = text.split("\\r?\\n", -1);
        if (lines.length == 0 || !lines[0].equals("!Type:Bank"))
            throw new ImportFailure("Supportato soltanto il tracciato QIF Bank selezionato");
        var result = new ArrayList<ParsedRow>();
        var fields = new LinkedHashMap<String, String>();
        boolean invalid = false;
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i];
            if (line.isEmpty()) continue;
            if (line.length() > 4000) throw new ImportFailure("Campo QIF oltre il limite");
            if (line.equals("^")) {
                if (result.size() >= MpsXlsxSupport.MAX_ROWS)
                    throw new ImportFailure("Massimo 5000 record per importazione");
                int position = result.size() + 1;
                String location = "Record " + position;
                try {
                    if (invalid || !fields.containsKey("D") || !fields.containsKey("T"))
                        throw new IllegalArgumentException();
                    String amount = fields.get("T");
                    if (!amount.matches("-?(?:[0-9]{1,3}(?:\\.[0-9]{3})*|[0-9]+),[0-9]{2}"))
                        throw new IllegalArgumentException();
                    amount = exactAmount(amount.replace(".", "").replace(',', '.'))
                            .toPlainString();
                    String description = (fields.getOrDefault("P", "") + " " + fields.getOrDefault("M", "")).strip();
                    if (description.isEmpty() || description.length() > 4000) throw new IllegalArgumentException();
                    result.add(new ParsedRow(
                            position,
                            location,
                            RowStatus.VALID,
                            null,
                            null,
                            LocalDate.parse(fields.get("D"), MpsXlsxSupport.DAY),
                            description,
                            amount,
                            "",
                            fields));
                } catch (Exception ex) {
                    result.add(new ParsedRow(
                            position,
                            location,
                            RowStatus.ERROR,
                            null,
                            null,
                            null,
                            "",
                            null,
                            "Record QIF non valido: date gg/MM/aaaa, importi italiani e campi D/P/M/T",
                            fields));
                }
                fields = new LinkedHashMap<>();
                invalid = false;
            } else {
                String key = line.substring(0, 1);
                if (!Set.of("D", "P", "M", "T").contains(key) || fields.containsKey(key)) invalid = true;
                fields.put(key, line.substring(1));
            }
        }
        if (!fields.isEmpty() || invalid) {
            if (result.size() >= MpsXlsxSupport.MAX_ROWS)
                throw new ImportFailure("Massimo 5000 record per importazione");
            result.add(new ParsedRow(
                    result.size() + 1,
                    "Ultimo record",
                    RowStatus.ERROR,
                    null,
                    null,
                    null,
                    "",
                    null,
                    "Record privo del terminatore ^",
                    fields));
        }
        if (result.isEmpty()) throw new ImportFailure("Nessun record QIF");
        return List.copyOf(result);
    }
}
