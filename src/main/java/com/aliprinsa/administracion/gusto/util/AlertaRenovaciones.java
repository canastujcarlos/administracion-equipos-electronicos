package main.java.com.aliprinsa.administracion.gusto.util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import main.java.com.aliprinsa.administracion.gusto.model.Telefono;
import main.java.com.aliprinsa.administracion.gusto.service.TelefonoService;

/**
 * Avisa al administrador de teléfonos vencidos o próximos a vencer su renovación
 * (2 años desde la fecha de asignación). Se muestra como máximo una vez al día,
 * la primera vez que se abre la app en esta computadora (se controla con un
 * archivo local; no requiere tocar la base de datos).
 */
public class AlertaRenovaciones {

    private static final int DIAS_AVISO = 30;   // avisa desde 30 días antes de vencer
    private static final String CSS = "/main/resources/css/equipos-view.css";
    private static final Path ARCHIVO_CONTROL =
            Path.of(System.getProperty("user.home"), ".gusto", "ultima_alerta_renovaciones.txt");

    private AlertaRenovaciones() { }

    /** Llamar justo después de mostrar la ventana principal (ya con el login hecho). */
    public static void mostrarSiCorresponde(Stage owner, TelefonoService service) {
        if (yaSeMostroHoy()) return;

        Task<List<Telefono>> task = new Task<>() {
            @Override protected List<Telefono> call() throws Exception {
                return service.listar(null, true);   // solo asignados: los únicos con renovación
            }
        };
        task.setOnSucceeded(ev -> {
            List<Telefono> relevantes = task.getValue().stream()
                    .filter(t -> t.renovacion() != null)
                    .filter(t -> ChronoUnit.DAYS.between(LocalDate.now(), t.renovacion()) <= DIAS_AVISO)
                    .sorted((a, b) -> a.renovacion().compareTo(b.renovacion()))
                    .toList();
            if (!relevantes.isEmpty()) mostrarVentana(owner, relevantes);
            marcarMostradaHoy();
        });
        task.setOnFailed(ev -> marcarMostradaHoy());   // si falla la consulta, no insistir hoy
        TareasBD.ejecutar(task);
    }

    private static boolean yaSeMostroHoy() {
        try {
            if (!Files.exists(ARCHIVO_CONTROL)) return false;
            String texto = Files.readString(ARCHIVO_CONTROL).trim();
            return LocalDate.parse(texto).isEqual(LocalDate.now());
        } catch (Exception e) {
            return false;   // archivo corrupto o ilegible: se muestra y se vuelve a escribir bien
        }
    }

    private static void marcarMostradaHoy() {
        try {
            Files.createDirectories(ARCHIVO_CONTROL.getParent());
            Files.writeString(ARCHIVO_CONTROL, LocalDate.now().toString());
        } catch (IOException ignorado) {
            // si no se pudo escribir, en el peor caso vuelve a salir mañana también: no es grave
        }
    }

    private static void mostrarVentana(Stage owner, List<Telefono> telefonos) {
        long vencidos = telefonos.stream().filter(t -> t.renovacion().isBefore(LocalDate.now())).count();
        long porVencer = telefonos.size() - vencidos;

        Label titulo = new Label("Renovaciones de teléfonos");
        titulo.getStyleClass().add("page-title");
        Label subtitulo = new Label(resumen(vencidos, porVencer));
        subtitulo.getStyleClass().add("page-subtitle");
        VBox encabezado = new VBox(2, titulo, subtitulo);

        ListView<Telefono> lista = new ListView<>();
        lista.getItems().setAll(telefonos);
        lista.setCellFactory(lv -> new ListCell<>() {
            @Override protected void updateItem(Telefono t, boolean vacio) {
                super.updateItem(t, vacio);
                if (vacio || t == null) { setGraphic(null); setText(null); return; }
                setGraphic(filaTelefono(t));
                setText(null);
            }
        });
        lista.setPrefHeight(Math.min(60.0 * telefonos.size() + 10, 340));
        lista.setFocusTraversable(false);

        Button btnOk = new Button("Entendido");
        btnOk.getStyleClass().add("btn-primario");
        btnOk.setDefaultButton(true);

        Stage dlg = new Stage();
        dlg.setTitle("Renovaciones de teléfonos");
        dlg.initOwner(owner);
        dlg.initModality(Modality.APPLICATION_MODAL);
        dlg.setResizable(false);
        btnOk.setOnAction(e -> dlg.close());

        HBox pieBotones = new HBox(btnOk);
        pieBotones.setAlignment(Pos.CENTER_RIGHT);

        VBox raiz = new VBox(14, encabezado, lista, pieBotones);
        raiz.getStyleClass().add("form-dialog");
        raiz.setPrefWidth(420);

        Scene scene = new Scene(raiz);
        scene.getStylesheets().add(AlertaRenovaciones.class.getResource(CSS).toExternalForm());
        dlg.setScene(scene);
        dlg.showAndWait();
    }

    private static String resumen(long vencidos, long porVencer) {
        if (vencidos > 0 && porVencer > 0)
            return vencidos + " vencido(s) y " + porVencer + " por vencer en los próximos " + DIAS_AVISO + " días.";
        if (vencidos > 0)
            return vencidos + " teléfono(s) con la renovación vencida.";
        return porVencer + " teléfono(s) por vencer en los próximos " + DIAS_AVISO + " días.";
    }

    private static HBox filaTelefono(Telefono t) {
        long dias = ChronoUnit.DAYS.between(LocalDate.now(), t.renovacion());
        boolean vencido = dias < 0;

        Label numero = new Label(t.numero() == null ? "(sin número)" : t.numero());
        numero.getStyleClass().add("campo-label");
        String responsable = t.responsableMostrado() == null ? "Sin responsable" : t.responsableMostrado();
        Label nombre = new Label(responsable);
        nombre.setStyle("-fx-text-fill: #5b7a9d; -fx-font-size: 12px;");
        VBox info = new VBox(1, numero, nombre);

        Label badge = new Label(vencido
                ? "Vencido hace " + Math.abs(dias) + " día(s)"
                : "Vence en " + dias + " día(s)");
        badge.getStyleClass().addAll("badge", vencido ? "badge-baja" : "badge-rep");

        Region espacio = new Region();
        HBox.setHgrow(espacio, Priority.ALWAYS);

        HBox fila = new HBox(10, info, espacio, badge);
        fila.setAlignment(Pos.CENTER_LEFT);
        fila.setPadding(new Insets(6, 4, 6, 4));
        return fila;
    }
}