package no.nav.veilarboppfolging.utils;

import no.nav.pto_schema.enums.arena.Formidlingsgruppe;

public class ArenaUtils {
    private static final Formidlingsgruppe ISERV = Formidlingsgruppe.ISERV;
    public static boolean erIserv(Formidlingsgruppe formidlingsgruppe) {
        return ISERV.equals(formidlingsgruppe);
    }
}
