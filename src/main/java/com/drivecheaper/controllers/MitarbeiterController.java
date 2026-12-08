package com.drivecheaper.controllers;

import com.drivecheaper.dao.MitarbeiterDAO;
import com.drivecheaper.model.Mitarbeiter;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.event.ActionEvent;

public class MitarbeiterController {



    @FXML
    private TableView<Mitarbeiter> tabelleMitarbeiter;
    @FXML
    private TableColumn<Mitarbeiter, Integer> colId;
    @FXML
    private TableColumn<Mitarbeiter, String> colVorname;
    @FXML
    private TableColumn<Mitarbeiter, String> colNachname;
    @FXML
    private TableColumn<Mitarbeiter, String> colEmail;
    @FXML
    private TableColumn<Mitarbeiter, String> colTelefon;


    @FXML
    private TextField txtVorname;
    @FXML
    private TextField txtNachname;
    @FXML
    private TextField txtEmail;
    @FXML
    private TextField txtTelefon;


    // Das Suchfeld
    @FXML private TextField txtSuche;

    // Speichert die Original-Liste für die Suche (bleibt dasselbe Objekt, nur der Inhalt wird ausgetauscht)
    private final ObservableList<Mitarbeiter> mitarbeiterListeOriginal = FXCollections.observableArrayList();
    private final FilteredList<Mitarbeiter> gefilterteMitarbeiter = new FilteredList<>(mitarbeiterListeOriginal, m -> true);

    @FXML
    public void onHomeClick(ActionEvent event) {
        ViewNavigator.navigate(event, "HomeView.fxml");
    }
    @FXML
    public void onFahrzeugeClick(ActionEvent event) {
        ViewNavigator.navigate(event, "FahrzeugView.fxml");
    }
    @FXML
    public void onMitarbeiterClick(ActionEvent event) {
        ViewNavigator.navigate(event, "MitarbeiterView.fxml");
    }
    @FXML
    public void onKundeClick(ActionEvent event) {
        ViewNavigator.navigate(event, "KundeView.fxml");
    }
    @FXML
    public void onMietvertragClick(ActionEvent event) {
        ViewNavigator.navigate(event, "MietvertragView.fxml");
    }

    @FXML
    public void initialize() {
        // Property-Namen muessen exakt zu den Getter-Methoden im Modell passen.
        colId.setCellValueFactory(new PropertyValueFactory<>("mitarbeiter_id"));
        colVorname.setCellValueFactory(new PropertyValueFactory<>("vorname"));
        colNachname.setCellValueFactory(new PropertyValueFactory<>("nachname"));
        colEmail.setCellValueFactory(new PropertyValueFactory<>("email"));
        colTelefon.setCellValueFactory(new PropertyValueFactory<>("telefonnummer"));

        tabelleMitarbeiter.getSelectionModel().selectedItemProperty().addListener((obs, alt, neu) -> {
            if (neu != null) {
                // Beim Tabellenklick Formular vorbelegen, damit Edit/Delete direkt moeglich ist.
                txtVorname.setText(neu.getVorname());
                txtNachname.setText(neu.getNachname());
                txtEmail.setText(neu.getEmail());
                txtTelefon.setText(neu.getTelefonnummer());
            }
        });

        // Damit das Formular geleert wird, wenn man ins "Leere" klickt ---
        tabelleMitarbeiter.setOnMouseClicked(event -> {
            if (tabelleMitarbeiter.getSelectionModel().getSelectedItem() == null) {
                onAbbrechen();
            }
        });

        sucheEinrichten();
        ladeMitarbeiter();
    }

    // Suche einmalig einrichten: Listener + gefilterte/sortierte Liste in die Tabelle
    private void sucheEinrichten() {
        if (txtSuche != null) {
            txtSuche.textProperty().addListener((observable, oldValue, newValue) ->
                    gefilterteMitarbeiter.setPredicate(mitarbeiter -> passtZurSuche(mitarbeiter, newValue)));
        }

        // Sortierung beibehalten
        SortedList<Mitarbeiter> sortedData = new SortedList<>(gefilterteMitarbeiter);
        sortedData.comparatorProperty().bind(tabelleMitarbeiter.comparatorProperty());
        tabelleMitarbeiter.setItems(sortedData);
    }

    // Hilfsmethode zum Laden: nur den Inhalt austauschen, der Suchfilter bleibt aktiv
    private void ladeMitarbeiter() {
        mitarbeiterListeOriginal.setAll(MitarbeiterDAO.ladeAlleMitarbeiter());
    }

    private boolean passtZurSuche(Mitarbeiter mitarbeiter, String suchText) {
        // Wenn das Suchfeld leer ist, zeige alle Mitarbeiter
        if (suchText == null || suchText.isBlank()) return true;

        String suchWort = suchText.toLowerCase();

        // Suchen nach Vorname, Nachname, Email oder Telefon
        if (mitarbeiter.getVorname() != null && mitarbeiter.getVorname().toLowerCase().contains(suchWort)) return true;
        if (mitarbeiter.getNachname() != null && mitarbeiter.getNachname().toLowerCase().contains(suchWort)) return true;
        if (mitarbeiter.getEmail() != null && mitarbeiter.getEmail().toLowerCase().contains(suchWort)) return true;
        if (mitarbeiter.getTelefonnummer() != null && mitarbeiter.getTelefonnummer().toLowerCase().contains(suchWort)) return true;

        return false; // Nichts gefunden -> Ausblenden!
    }

    @FXML
    public void onHinzufuegen() {
        if (!eingabeValidieren()) {
            return;
        }

        boolean erfolg = MitarbeiterDAO.mitarbeiterHinzufuegen(
                txtVorname.getText(), txtNachname.getText(), txtEmail.getText(), txtTelefon.getText()
        );
        if (erfolg) {
            zeigeMeldung(Alert.AlertType.INFORMATION, "Erfolg", "Der Mitarbeiter wurde erfolgreich gespeichert!");
            ladeMitarbeiter();
            onAbbrechen(); // Felder automatisch leeren
        } else {
            zeigeMeldung(Alert.AlertType.ERROR, "Fehler", "Mitarbeiter konnte nicht gespeichert werden.");
        }
    }

    @FXML
    public void onBearbeiten() {
        Mitarbeiter ausgewaehlt = tabelleMitarbeiter.getSelectionModel().getSelectedItem();
        if (ausgewaehlt == null) {
            zeigeMeldung(Alert.AlertType.WARNING, "Hinweis", "Bitte wähle zuerst einen Mitarbeiter aus der Tabelle aus.");
            return;
        }
        if (!eingabeValidieren()) {
            return;
        }

        ausgewaehlt.setVorname(txtVorname.getText());
        ausgewaehlt.setNachname(txtNachname.getText());
        ausgewaehlt.setEmail(txtEmail.getText());
        ausgewaehlt.setTelefonnummer(txtTelefon.getText());

        boolean erfolg = MitarbeiterDAO.mitarbeiterBearbeiten(ausgewaehlt);
        if (erfolg) {
            zeigeMeldung(Alert.AlertType.INFORMATION, "Erfolg", "Der Mitarbeiter wurde erfolgreich bearbeitet!");
            ladeMitarbeiter();
            onAbbrechen(); // Felder automatisch leeren
        } else {
            zeigeMeldung(Alert.AlertType.ERROR, "Fehler", "Mitarbeiter konnte nicht bearbeitet werden.");
        }
    }

    @FXML
    public void onLoeschen() {
        Mitarbeiter ausgewaehlt = tabelleMitarbeiter.getSelectionModel().getSelectedItem();
        if (ausgewaehlt == null) {
            zeigeMeldung(Alert.AlertType.WARNING, "Hinweis", "Bitte wähle zuerst einen Mitarbeiter zum Löschen aus.");
            return;
        }

        boolean erfolg = MitarbeiterDAO.mitarbeiterLoeschen(ausgewaehlt.getMitarbeiter_id());
        if (erfolg) {
            zeigeMeldung(Alert.AlertType.INFORMATION, "Erfolg", "Der Mitarbeiter wurde erfolgreich gelöscht!");
            ladeMitarbeiter();
            onAbbrechen(); // Felder automatisch leeren
        } else {
            zeigeMeldung(Alert.AlertType.ERROR, "Fehler", "Mitarbeiter konnte nicht gelöscht werden (Hat er evtl. noch Mietverträge?).");
        }
    }

    @FXML
    public void onAbbrechen() {
        felderLeeren();
        tabelleMitarbeiter.getSelectionModel().clearSelection();
    }

    @FXML
    public void onAktualisieren() {
        ladeMitarbeiter();
        onAbbrechen(); // --- NEU: Löscht die Auswahl beim Klicken auf Aktualisieren ---
    }

    private boolean eingabeValidieren() {
        // Schlanke Pflichtfeldpruefung auf Controller-Ebene.
        if (txtVorname.getText().isBlank() || txtNachname.getText().isBlank() ||
                txtEmail.getText().isBlank() || txtTelefon.getText().isBlank()) {
            zeigeMeldung(Alert.AlertType.WARNING, "Eingabefehler", "Bitte fülle alle Textfelder aus.");
            return false;
        }
        return true;
    }

    private void felderLeeren() {
        txtVorname.clear();
        txtNachname.clear();
        txtEmail.clear();
        txtTelefon.clear();
    }

    private void zeigeMeldung(Alert.AlertType type, String titel, String text) {
        Alert alert = new Alert(type);
        alert.setTitle(titel);
        alert.setHeaderText(null);
        alert.setContentText(text);
        alert.showAndWait();
    }
}