package it.musina.imports;

/**
 * Natura economica della categoria (ADR 0023, formule di DOMAIN.md): decide la riga del report del movimento. Gli
 * accrediti in una categoria di consumo sono rimborsi e riducono i consumi.
 */
public enum CategoryNature {
    INCOME("Redditi"),
    CONSUMPTION("Consumi"),
    OTHER_OUTFLOW("Altre uscite"),
    OTHER_INFLOW("Altre entrate"),
    TRANSFER("Trasferimenti"),
    UNCLEAR("Da chiarire");

    private final String label;

    CategoryNature(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
