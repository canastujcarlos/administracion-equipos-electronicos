package main.java.com.aliprinsa.administracion.gusto.controller;

import java.util.List;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.model.Telefono;
import main.java.com.aliprinsa.administracion.gusto.repository.TelefonoRepository;
import main.java.com.aliprinsa.administracion.gusto.service.TelefonoService;
import main.java.com.aliprinsa.administracion.gusto.util.ManejadorErrores;
import main.java.com.aliprinsa.administracion.gusto.util.ReglaNegocioException;
import main.java.com.aliprinsa.administracion.gusto.util.TareasBD;

public class TelefonoFormController {

    @FXML private Label lblTitulo, lblError;
    @FXML private TextField txtImei, txtNumero;
    @FXML private ComboBox<String> cmbMarca, cmbCapacidad;

    private final TelefonoService service = new TelefonoService(new TelefonoRepository());
    private boolean guardado = false;
    private boolean ocupado = false;
    private Telefono editado = null;   // null = alta

    /** Modo edición. Se llama justo después de cargar el FXML (antes de que lleguen los catálogos). */
    public void setTelefono(Telefono t) {
        this.editado = t;
        lblTitulo.setText("Editar teléfono");
        txtImei.setText(t.imei());
        txtNumero.setText(t.numero());
        cmbMarca.setValue(t.marca());
        String cap = String.valueOf(t.capacidadGb());
        if (!cmbCapacidad.getItems().contains(cap)) cmbCapacidad.getItems().add(cap);
        cmbCapacidad.setValue(cap);
}

    public boolean seGuardo() { return guardado; }

    @FXML
    private void initialize() {
        cmbCapacidad.setItems(FXCollections.observableArrayList(TelefonoService.CAPACIDADES_GB.stream().map(String::valueOf).toList()));
        Task<List<Catalogo>> task = new Task<>() {
            @Override protected List<Catalogo> call() throws Exception { return service.marcas(); }
        };
        task.setOnSucceeded(ev -> cmbMarca.setItems(FXCollections.observableArrayList(
                task.getValue().stream().map(Catalogo::nombre).toList())));
        task.setOnFailed(ev -> mostrarError(ManejadorErrores.mensajeParaUsuario(task.getException())));
        TareasBD.ejecutar(task);
    }

    @FXML
    private void guardar() {
        if (ocupado) return;
        lblError.setText("");

        String imei = txtImei.getText();
        String numero = txtNumero.getText();
        String marca = cmbMarca.getEditor().getText();       // lo escrito o lo elegido
        String capSel = cmbCapacidad.getValue();
        if (capSel == null) {
            mostrarError("Selecciona la capacidad.");
            return;
        }
        final int capacidad = Integer.parseInt(capSel);
        
        ocupado = true;

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                if (marca == null || marca.isBlank()) throw new ReglaNegocioException("Selecciona la marca.");
                Catalogo m = service.crearMarca(marca);       // devuelve la existente o la crea
                if (editado == null) service.crear(imei, m.id(), numero, capacidad);
                else service.editar(editado, imei, m.id(), numero, capacidad);
                return null;
            }
        };
        task.setOnSucceeded(ev -> {
            guardado = true;
            ((Stage) lblError.getScene().getWindow()).close();
        });
        task.setOnFailed(ev -> {
            ocupado = false;
            mostrarError(ManejadorErrores.mensajeParaUsuario(task.getException()));
        });
        TareasBD.ejecutar(task);
    }

    @FXML
    private void cancelar() {
        ((Stage) lblError.getScene().getWindow()).close();
    }

    private void mostrarError(String msg) {
        Platform.runLater(() -> lblError.setText(msg));
    }
} 
