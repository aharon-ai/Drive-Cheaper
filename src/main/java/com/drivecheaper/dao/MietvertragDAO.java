package com.drivecheaper.dao;

import io.github.cdimascio.dotenv.Dotenv;
import java.sql.Connection;
import java.sql.Date;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/**
 * Mietverträge und der dazugehörige Fahrzeugstatus.
 *
 * Regel: Ein Vertrag ist "aktiv", solange zurueckgegeben = 0 ist. Nur ein aktiver Vertrag
 * hält sein Fahrzeug auf "vermietet" (status = 0). Alle Änderungen an Vertrag UND Fahrzeugstatus
 * laufen in einer Transaktion, damit beides nie auseinanderläuft.
 *
 * Fachliche Fehler (z.B. "Fahrzeug ist schon vermietet") werden als IllegalStateException
 * mit einer lesbaren Meldung geworfen, damit der Controller sie anzeigen kann.
 */
public class MietvertragDAO {
    private static final Dotenv dotenv = Dotenv.load();
    private static final String connectionURL = dotenv.get("DB_URL");
    private static final String user = dotenv.get("DB_USER");
    private static final String password = dotenv.get("DB_PASSWORD");

    private static final String ZURUECK_COL = "zurueckgegeben";
    private static boolean schemaGeprueft = false;

    public static class MietvertragUebersicht {
        private final int mietvertragId, kundeId, fahrzeugId, mitarbeiterId;
        private final LocalDate startdatum, endedatum;
        private final double mietTage, tageskosten, rabatt, gesamtkosten;
        private final boolean zurueckgegeben;

        public MietvertragUebersicht(int mietvertragId, int kundeId, int fahrzeugId, int mitarbeiterId,
                                     LocalDate startdatum, LocalDate endedatum, double mietTage,
                                     double tageskosten, double rabatt, double gesamtkosten,
                                     boolean zurueckgegeben) {
            this.mietvertragId = mietvertragId;
            this.kundeId = kundeId;
            this.fahrzeugId = fahrzeugId;
            this.mitarbeiterId = mitarbeiterId;
            this.startdatum = startdatum;
            this.endedatum = endedatum;
            this.mietTage = mietTage;
            this.tageskosten = tageskosten;
            this.rabatt = rabatt;
            this.gesamtkosten = gesamtkosten;
            this.zurueckgegeben = zurueckgegeben;
        }

        public int getMietvertragId() { return mietvertragId; }
        public int getKundeId() { return kundeId; }
        public int getFahrzeugId() { return fahrzeugId; }
        public int getMitarbeiterId() { return mitarbeiterId; }
        public LocalDate getStartdatum() { return startdatum; }
        public LocalDate getEndedatum() { return endedatum; }
        public double getMietTage() { return mietTage; }
        public double getTageskosten() { return tageskosten; }
        public double getRabatt() { return rabatt; }
        public double getGesamtkosten() { return gesamtkosten; }
        public boolean isZurueckgegeben() { return zurueckgegeben; }
        public boolean isAktiv() { return !zurueckgegeben; }
    }

    public static ObservableList<MietvertragUebersicht> ladeAlleMietvertraege() {
        ObservableList<MietvertragUebersicht> liste = FXCollections.observableArrayList();
        try (Connection connection = verbinden()) {
            Names n = names(connection);
            String query = "SELECT " + n.idCol + ", " + n.kundeIdCol + ", " + n.fahrzeugIdCol + ", " +
                    n.mitarbeiterIdCol + ", " + n.startCol + ", " + n.endeCol + ", " +
                    n.tageCol + ", " + n.tagesPreisCol + ", " + n.rabattCol + ", " + n.kostenCol + ", " +
                    n.zurueckCol + " FROM " + n.table + " ORDER BY " + n.idCol + " DESC";
            try (PreparedStatement statement = connection.prepareStatement(query);
                 ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    Date start = resultSet.getDate(5);
                    Date ende = resultSet.getDate(6);
                    liste.add(new MietvertragUebersicht(
                            resultSet.getInt(1), resultSet.getInt(2), resultSet.getInt(3), resultSet.getInt(4),
                            start == null ? null : start.toLocalDate(),
                            ende == null ? null : ende.toLocalDate(),
                            resultSet.getDouble(7), resultSet.getDouble(8),
                            resultSet.getDouble(9), resultSet.getDouble(10),
                            resultSet.getBoolean(11)
                    ));
                }
            }
        } catch (SQLException e) {
            System.out.println("Mietvertrag laden Fehler: " + e.getMessage());
        }
        return liste;
    }

    public static boolean mietvertragHinzufuegen(int kundeId, int fahrzeugId, int mitarbeiterId,
                                                 LocalDate startdatum, LocalDate endedatum,
                                                 double tage, double tagesPreis, double rabatt, double gesamtkosten) {
        try (Connection connection = verbinden()) {
            Names n = names(connection);
            connection.setAutoCommit(false);
            try {
                // Fahrzeug sperren und prüfen, ob es (noch) verfügbar ist -> keine Doppelvermietung
                if (!fahrzeugIstVerfuegbar(connection, n, fahrzeugId)) {
                    throw new IllegalStateException("Das Fahrzeug ist nicht (mehr) verfügbar.");
                }

                String query = "INSERT INTO " + n.table + " (" + n.kundeIdCol + ", " + n.fahrzeugIdCol + ", " +
                        n.mitarbeiterIdCol + ", " + n.startCol + ", " + n.endeCol + ", " +
                        n.tageCol + ", " + n.tagesPreisCol + ", " + n.rabattCol + ", " + n.kostenCol + ", " +
                        n.zurueckCol + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 0)";
                try (PreparedStatement statement = connection.prepareStatement(query)) {
                    statement.setInt(1, kundeId);
                    statement.setInt(2, fahrzeugId);
                    statement.setInt(3, mitarbeiterId);
                    statement.setDate(4, Date.valueOf(startdatum));
                    statement.setDate(5, Date.valueOf(endedatum));
                    statement.setDouble(6, tage);
                    statement.setDouble(7, tagesPreis);
                    statement.setDouble(8, rabatt);
                    statement.setDouble(9, gesamtkosten);
                    statement.executeUpdate();
                }

                // Fahrzeug auf "vermietet" (0) setzen
                setzeFahrzeugStatus(connection, n, fahrzeugId, false);

                connection.commit();
                return true;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            System.out.println("Mietvertrag speichern Fehler: " + e.getMessage());
            return false;
        }
    }

    public static boolean mietvertragBearbeiten(int mietvertragId, int kundeId, int fahrzeugId, int mitarbeiterId,
                                                LocalDate startdatum, LocalDate endedatum,
                                                double tage, double tagesPreis, double rabatt, double gesamtkosten) {
        try (Connection connection = verbinden()) {
            Names n = names(connection);
            connection.setAutoCommit(false);
            try {
                VertragZustand alt = ladeZustand(connection, n, mietvertragId);
                if (alt == null) {
                    throw new IllegalStateException("Der Mietvertrag existiert nicht mehr.");
                }

                // Fahrzeug wurde in einem AKTIVEN Vertrag getauscht -> Status beider Autos anpassen
                if (alt.fahrzeugId != fahrzeugId && !alt.zurueckgegeben) {
                    if (!fahrzeugIstVerfuegbar(connection, n, fahrzeugId)) {
                        throw new IllegalStateException("Das neue Fahrzeug ist nicht verfügbar.");
                    }
                    setzeFahrzeugStatus(connection, n, alt.fahrzeugId, true);  // altes Auto wieder frei
                    setzeFahrzeugStatus(connection, n, fahrzeugId, false);     // neues Auto vermietet
                }

                String query = "UPDATE " + n.table + " SET " +
                        n.kundeIdCol + " = ?, " + n.fahrzeugIdCol + " = ?, " + n.mitarbeiterIdCol + " = ?, " +
                        n.startCol + " = ?, " + n.endeCol + " = ?, " + n.tageCol + " = ?, " +
                        n.tagesPreisCol + " = ?, " + n.rabattCol + " = ?, " + n.kostenCol + " = ? WHERE " + n.idCol + " = ?";
                boolean erfolg;
                try (PreparedStatement statement = connection.prepareStatement(query)) {
                    statement.setInt(1, kundeId);
                    statement.setInt(2, fahrzeugId);
                    statement.setInt(3, mitarbeiterId);
                    statement.setDate(4, Date.valueOf(startdatum));
                    statement.setDate(5, Date.valueOf(endedatum));
                    statement.setDouble(6, tage);
                    statement.setDouble(7, tagesPreis);
                    statement.setDouble(8, rabatt);
                    statement.setDouble(9, gesamtkosten);
                    statement.setInt(10, mietvertragId);
                    erfolg = statement.executeUpdate() > 0;
                }

                connection.commit();
                return erfolg;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            System.out.println("Mietvertrag bearbeiten Fehler: " + e.getMessage());
            return false;
        }
    }

    public static boolean mietvertragLoeschen(int mietvertragId) {
        try (Connection connection = verbinden()) {
            Names n = names(connection);
            connection.setAutoCommit(false);
            try {
                VertragZustand zustand = ladeZustand(connection, n, mietvertragId);
                if (zustand == null) {
                    connection.rollback();
                    return false;
                }

                String query = "DELETE FROM " + n.table + " WHERE " + n.idCol + " = ?";
                try (PreparedStatement statement = connection.prepareStatement(query)) {
                    statement.setInt(1, mietvertragId);
                    statement.executeUpdate();
                }

                // Nur ein AKTIVER Vertrag gibt sein Auto frei. Ein beendeter Vertrag darf den Status
                // nicht anfassen - das Auto könnte inzwischen in einem neuen Vertrag vermietet sein.
                if (!zustand.zurueckgegeben) {
                    setzeFahrzeugStatus(connection, n, zustand.fahrzeugId, true);
                }

                connection.commit();
                return true;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            System.out.println("Mietvertrag loeschen Fehler: " + e.getMessage());
            return false;
        }
    }

    // --- Auto zurückgeben: Vertrag beenden UND Fahrzeug wieder freigeben ---
    public static boolean autoZurueckgeben(int mietvertragId) {
        try (Connection connection = verbinden()) {
            Names n = names(connection);
            connection.setAutoCommit(false);
            try {
                VertragZustand zustand = ladeZustand(connection, n, mietvertragId);
                if (zustand == null) {
                    throw new IllegalStateException("Der Mietvertrag existiert nicht mehr.");
                }
                if (zustand.zurueckgegeben) {
                    throw new IllegalStateException("Dieser Vertrag ist bereits beendet - das Auto wurde schon zurückgegeben.");
                }

                String query = "UPDATE " + n.table + " SET " + n.zurueckCol + " = 1 WHERE " + n.idCol + " = ?";
                try (PreparedStatement statement = connection.prepareStatement(query)) {
                    statement.setInt(1, mietvertragId);
                    statement.executeUpdate();
                }
                setzeFahrzeugStatus(connection, n, zustand.fahrzeugId, true);

                connection.commit();
                return true;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            System.out.println("Fehler beim Auto zurückgeben: " + e.getMessage());
            return false;
        }
    }

    // Hat das Fahrzeug gerade einen aktiven (nicht zurückgegebenen) Vertrag?
    public static boolean hatAktivenVertrag(int fahrzeugId) {
        try (Connection connection = verbinden()) {
            Names n = names(connection);
            String query = "SELECT COUNT(*) FROM " + n.table +
                    " WHERE " + n.fahrzeugIdCol + " = ? AND " + n.zurueckCol + " = 0";
            try (PreparedStatement statement = connection.prepareStatement(query)) {
                statement.setInt(1, fahrzeugId);
                try (ResultSet rs = statement.executeQuery()) {
                    return rs.next() && rs.getInt(1) > 0;
                }
            }
        } catch (SQLException e) {
            System.out.println("Fehler beim Prüfen aktiver Verträge: " + e.getMessage());
            // Im Zweifel "ja", damit kein vermietetes Auto versehentlich freigegeben wird
            return true;
        }
    }

    // ------------------------------------------------------------------------------------------
    // Hilfsmethoden
    // ------------------------------------------------------------------------------------------

    private static Connection verbinden() throws SQLException {
        return DriverManager.getConnection(connectionURL, user, password);
    }

    private static boolean fahrzeugIstVerfuegbar(Connection connection, Names n, int fahrzeugId) throws SQLException {
        // FOR UPDATE sperrt die Zeile bis zum Commit -> zwei gleichzeitige Buchungen sind nicht möglich
        String query = "SELECT " + n.fStatusCol + " FROM " + n.fTable + " WHERE " + n.fIdCol + " = ? FOR UPDATE";
        try (PreparedStatement statement = connection.prepareStatement(query)) {
            statement.setInt(1, fahrzeugId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() && rs.getBoolean(1);
            }
        }
    }

    private static void setzeFahrzeugStatus(Connection connection, Names n, int fahrzeugId, boolean verfuegbar) throws SQLException {
        String query = "UPDATE " + n.fTable + " SET " + n.fStatusCol + " = ? WHERE " + n.fIdCol + " = ?";
        try (PreparedStatement statement = connection.prepareStatement(query)) {
            statement.setBoolean(1, verfuegbar);
            statement.setInt(2, fahrzeugId);
            statement.executeUpdate();
        }
    }

    private static VertragZustand ladeZustand(Connection connection, Names n, int mietvertragId) throws SQLException {
        String query = "SELECT " + n.fahrzeugIdCol + ", " + n.zurueckCol + " FROM " + n.table +
                " WHERE " + n.idCol + " = ? FOR UPDATE";
        try (PreparedStatement statement = connection.prepareStatement(query)) {
            statement.setInt(1, mietvertragId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? new VertragZustand(rs.getInt(1), rs.getBoolean(2)) : null;
            }
        }
    }

    private record VertragZustand(int fahrzeugId, boolean zurueckgegeben) { }

    /**
     * Legt die Spalte "zurueckgegeben" an, falls sie fehlt, und füllt sie für alte Verträge.
     * Läuft pro Programmstart nur einmal und darf beliebig oft wiederholt werden.
     *
     * Die Spalte darf NULL sein: NULL heißt "noch nicht eingeordnet" und wird hier aus dem
     * aktuellen Fahrzeugstatus abgeleitet. Bricht das Programm mittendrin ab, wird der Rest
     * beim nächsten Start nachgeholt.
     */
    private static synchronized void schemaSicherstellen(Connection connection, String table,
                                                         String fahrzeugIdCol, String idCol,
                                                         String fTable, String fIdCol, String fStatusCol) throws SQLException {
        if (schemaGeprueft) return;

        try (Statement st = connection.createStatement()) {
            if (!SchemaResolver.hasColumn(connection, table, ZURUECK_COL)) {
                st.executeUpdate("ALTER TABLE " + table + " ADD COLUMN " + ZURUECK_COL + " BOOLEAN NULL");
                System.out.println("Spalte '" + ZURUECK_COL + "' in Tabelle '" + table + "' angelegt.");
            }

            // 1. Auto ist verfügbar (oder gelöscht) -> Vertrag ist beendet
            st.executeUpdate("UPDATE " + table + " m LEFT JOIN " + fTable + " f ON f." + fIdCol + " = m." + fahrzeugIdCol +
                    " SET m." + ZURUECK_COL + " = 1" +
                    " WHERE m." + ZURUECK_COL + " IS NULL AND (f." + fIdCol + " IS NULL OR f." + fStatusCol + " = 1)");

            // 2. Auto ist vermietet -> nur der neueste Vertrag des Autos ist aktiv, ältere sind beendet
            st.executeUpdate("UPDATE " + table + " m JOIN (SELECT " + fahrzeugIdCol + " AS fid, MAX(" + idCol + ") AS maxid FROM " +
                    table + " GROUP BY " + fahrzeugIdCol + ") x ON x.fid = m." + fahrzeugIdCol +
                    " SET m." + ZURUECK_COL + " = 1" +
                    " WHERE m." + ZURUECK_COL + " IS NULL AND m." + idCol + " < x.maxid");

            // 3. Der Rest ist der aktuelle, aktive Vertrag
            st.executeUpdate("UPDATE " + table + " SET " + ZURUECK_COL + " = 0 WHERE " + ZURUECK_COL + " IS NULL");
        }
        schemaGeprueft = true;
    }

    private static Names names(Connection connection) throws SQLException {
        String table = SchemaResolver.table(connection, "mietvertrag", "Mietvertrag");
        String idCol = SchemaResolver.column(connection, table, "mietvertrag_id", "mietvertragId", "id");
        String kundeIdCol = SchemaResolver.column(connection, table, "kunde_id", "kunden_id", "kundeId");
        String fahrzeugIdCol = SchemaResolver.column(connection, table, "fahrzeug_id", "fahrzeugId");
        String mitarbeiterIdCol = SchemaResolver.column(connection, table, "mitarbeiter_id", "mitarbeiterId");
        String startCol = SchemaResolver.column(connection, table, "mietBeginn", "startdatum", "startDatum");
        String endeCol = SchemaResolver.column(connection, table, "mietEnde", "endedatum", "endDatum");

        String tageCol = SchemaResolver.column(connection, table, "mietTage", "miettage");
        String tagesPreisCol = SchemaResolver.column(connection, table, "tagesPreis", "tagespreis");
        String rabattCol = SchemaResolver.column(connection, table, "rabbatProzent", "rabattProzent", "rabatt");
        String kostenCol = SchemaResolver.column(connection, table, "gesamtPreis", "gesamtkosten", "summe");

        String fTable = SchemaResolver.table(connection, "fahrzeug", "Fahrzeug");
        String fIdCol = SchemaResolver.column(connection, fTable, "fahrzeug_id", "fahrzeugId", "id");
        String fStatusCol = SchemaResolver.column(connection, fTable, "status");

        schemaSicherstellen(connection, table, fahrzeugIdCol, idCol, fTable, fIdCol, fStatusCol);

        return new Names(table, idCol, kundeIdCol, fahrzeugIdCol, mitarbeiterIdCol, startCol, endeCol,
                tageCol, tagesPreisCol, rabattCol, kostenCol, ZURUECK_COL, fTable, fIdCol, fStatusCol);
    }

    private record Names(String table, String idCol, String kundeIdCol, String fahrzeugIdCol, String mitarbeiterIdCol,
                         String startCol, String endeCol, String tageCol, String tagesPreisCol, String rabattCol,
                         String kostenCol, String zurueckCol, String fTable, String fIdCol, String fStatusCol) { }
}
