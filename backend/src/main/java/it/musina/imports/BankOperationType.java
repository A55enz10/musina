package it.musina.imports;

import java.text.Normalizer;
import java.util.EnumSet;
import java.util.Locale;
import java.util.regex.Pattern;

/** Tipo bancario di consultazione, senza classificazioni economiche persistenti. */
public enum BankOperationType {
    POS(
            "Pagamenti POS",
            "\\b(?:P\\.?O\\.?S|PAGAMENT[OI] (?:PAGO)?BANCOMAT)\\b",
            "^(?:(?:PAGAMENT[OI]|PAGAM|PAG|ADDEBIT[OI]|OPERAZION[EI])[. :\\-]+)?(?:P\\.?O\\.?S|PAGOBANCOMAT)\\b"),
    SEPA(
            "Addebiti SEPA",
            "\\b(?:SDD|ADDEBIT[OI](?: DIRETT[OI])? SEPA|DOMICILIAZION[EI] SEPA|SEPA DIRECT DEBIT)\\b",
            "^(?:ADDEBIT[OI] DIRETT[OI][. :\\-]+)?(?:(?:PAGAMENT[OI]|ADDEBIT[OI]) )?(?:SDD|ADDEBIT[OI](?: DIRETT[OI])? SEPA|DOMICILIAZION[EI] SEPA|SEPA DIRECT DEBIT)\\b"),
    WITHDRAWAL(
            "Prelievi",
            "\\b(?:PRELIEV[OI]|PRELEVAMENT[OI]|RITIRO CONTANT[EI])\\b",
            "^(?:PRELIEV[OI]|PRELEVAMENT[OI]|RITIRO CONTANT[EI])\\b"),
    TRANSFER(
            "Bonifici",
            "\\bBONIFIC[OI]\\b",
            "^(?:(?:DISPOSIZIONE|DISP|ADDEBITO)[. :\\-]+(?:DI )?)?BONIF(?:IC[OI])?\\b"),
    FEES(
            "Commissioni e spese bancarie",
            "\\b(?:COMMISSION[EI]|COMPETENZE|SPESE (?:TENUTA|GESTIONE|CONTO|BANCARIE)|ADDEBITO SPESE|CANONE (?:CONTO|CARTA))\\b",
            "^(?:(?:SPESE E )?COMMISSION[EI]|SPESE (?:TENUTA|GESTIONE|CONTO|BANCARIE)|CANONE (?:CONTO|CARTA))\\b"),
    CARD(
            "Pagamenti con carta",
            "\\b(?:ADDEBIT[OI] CART[AE]|UTILIZZO CART[AE]|PAGAMENT[OI] (?:CON )?CART[AE])\\b",
            "^(?:ADDEBIT[OI] CART[AE]|UTILIZZO CART[AE]|PAGAMENT[OI] (?:CON )?CART[AE])\\b"),
    INTERNAL_TRANSFER("Giroconti", "\\bGIROCONT[OI]\\b", "^GIROCONT[OI]\\b"),
    TOP_UP("Ricariche", "\\bRICARIC(?:A|HE)\\b", "^RICARIC(?:A|HE)\\b"),
    TAX(
            "Imposte e tributi",
            "\\b(?:IMPOST[AE]|BOLLO|F24|TRIBUT[IO])\\b",
            "^(?:(?:PAGAMENT[OI]|ADDEBIT[OI]) )?(?:IMPOST[AE]|BOLLO|F24|TRIBUT[IO])\\b"),
    INSTALLMENT(
            "Rate e finanziamenti",
            "\\b(?:RATA|RATE|MUTU[OI]|FINANZIAMENT[OI]|PRESTIT[OI])\\b",
            "^(?:(?:PAGAMENT[OI]|ADDEBIT[OI]) )?(?:RATA|RATE|MUTU[OI]|FINANZIAMENT[OI]|PRESTIT[OI])\\b"),
    UNKNOWN("Da classificare", "(?!)", "(?!)");

    private final String label;
    private final Pattern causePattern, descriptionPattern;

    BankOperationType(String label, String cause, String description) {
        this.label = label;
        causePattern = Pattern.compile(cause);
        descriptionPattern = Pattern.compile(description);
    }

    public String label() {
        return label;
    }

    public static BankOperationType recognize(String cause, String description) {
        String normalizedCause = normalize(cause);
        var found = EnumSet.noneOf(BankOperationType.class);
        for (var type : values()) {
            if (type.causePattern.matcher(normalizedCause).find()) {
                found.add(type);
            }
        }
        var specific = found.clone();
        specific.retainAll(EnumSet.of(FEES, INTERNAL_TRANSFER, TOP_UP, TAX, INSTALLMENT));
        if (specific.size() == 1) return specific.iterator().next();
        if (specific.size() > 1 || found.size() > 1) return UNKNOWN;
        if (!found.isEmpty()) return found.iterator().next();
        // Senza una causale riconoscibile, serve una dicitura bancaria in apertura.
        String normalizedDescription = normalize(description);
        for (var type : values())
            if (type.descriptionPattern.matcher(normalizedDescription).find()) return type;
        return UNKNOWN;
    }

    private static String normalize(String text) {
        return text == null
                ? ""
                : Normalizer.normalize(text, Normalizer.Form.NFKD)
                        .replaceAll("\\p{M}", "")
                        .toUpperCase(Locale.ROOT)
                        .replaceAll("[\\s\\p{Z}]+", " ")
                        .strip();
    }
}
