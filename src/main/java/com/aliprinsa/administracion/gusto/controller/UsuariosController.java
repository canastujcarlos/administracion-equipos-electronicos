package main.java.com.aliprinsa.administracion.gusto.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.model.Usuario;
import main.java.com.aliprinsa.administracion.gusto.repository.UsuarioRepository;
import main.java.com.aliprinsa.administracion.gusto.service.UsuarioService;
import main.java.com.aliprinsa.administracion.gusto.util.TareasBD;
import main.java.com.aliprinsa.administracion.gusto.util.ManejadorErrores;
import main.java.com.aliprinsa.administracion.gusto.util.SesionActual;

public class UsuariosController {

    private static final String FORM_FXML = "/main/resources/view/usuario-form-view.fxml";
    private static final String CSS = "/main/resources/css/equipos-view.css";

    @FXML private TextField txtBuscar;
    @FXML private ComboBox<Catalogo> cmbRol;
    @FXML private Label lblResultados;
    @FXML private Button btnEditar, btnPassword, btnEliminar;

    @FXML private TableView<Usuario> tabla;
    @FXML private TableColumn<Usuario, String> colNombre, colCorreo, colDepartamento, colRol, colEstado;

    private final UsuarioService service = new UsuarioService(new UsuarioRepository());

    @FXML
    private void initialize() {
        colNombre.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().nombreCompleto()));
        colCorreo.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().username()));
        colDepartamento.setCellValueFactory(c -> new ReadOnlyStringWrapper(
                c.getValue().departamento() == null ? "—" : c.getValue().departamento()));
        colRol.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().rol()));
        colEstado.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().activo() ? "Activo" : "Inactivo"));

        // Rol y Estado como insignias pastel (mismas clases CSS que Computadoras)
        colRol.setCellFactory(col -> celdaInsignia(
                r -> "Administrador".equalsIgnoreCase(r) ? "badge-admin" : "badge-otro"));
        colEstado.setCellFactory(col -> celdaInsignia(
                e -> "Activo".equals(e) ? "badge-ok" : "badge-baja"));

        btnEditar.disableProperty().bind(tabla.getSelectionModel().selectedItemProperty().isNull());
        btnPassword.disableProperty().bind(tabla.getSelectionModel().selectedItemProperty().isNull());
        btnEliminar.disableProperty().bind(tabla.getSelectionModel().selectedItemProperty().isNull());
        tabla.setOnMouseClicked(ev -> { if (ev.getClickCount() == 2) editar(); });

        txtBuscar.setOnAction(e -> cargar());
        cargarFiltros();
    }

    /** Celda que pinta el texto como insignia; la clase de color la decide la función recibida. */
    private static TableCell<Usuario, String> celdaInsignia(Function<String, String> claseDe) {
        return new TableCell<>() {
            private final Label badge = new Label();
            @Override protected void updateItem(String texto, boolean empty) {
                super.updateItem(texto, empty);
                if (empty || texto == null) { setGraphic(null); setText(null); return; }
                badge.setText(texto);
                badge.getStyleClass().setAll("badge", claseDe.apply(texto));
                setGraphic(badge);
                setText(null);
            }
        };
    }

    private void cargarFiltros() {
        Task<List<Catalogo>> task = new Task<>() {
            @Override protected List<Catalogo> call() throws Exception {
                return service.roles();
            }
        };
        task.setOnSucceeded(ev -> {
            List<Catalogo> l = new ArrayList<>();
            l.add(new Catalogo(0, "Todos"));
            l.addAll(task.getValue());
            cmbRol.setItems(FXCollections.observableArrayList(l));
            cmbRol.getSelectionModel().selectFirst();
            cmbRol.setOnAction(e -> cargar());
            cargar();
        });
        task.setOnFailed(ev -> error("No se pudieron cargar los filtros", task.getException()));
        TareasBD.ejecutar(task);
    }

    @FXML
    private void cargar() {
        String texto = txtBuscar.getText();
        Catalogo rol = cmbRol.getValue();
        Integer rolId = rol == null ? null : rol.id();

        Task<List<Usuario>> task = new Task<>() {
            @Override protected List<Usuario> call() throws Exception {
                return service.listar(texto, rolId);
            }
        };
        task.setOnSucceeded(ev -> {
            tabla.setItems(FXCollections.observableArrayList(task.getValue()));
            lblResultados.setText(task.getValue().size() + " usuario(s)");
        });
        task.setOnFailed(ev -> error("No se pudieron cargar los usuarios", task.getException()));
        TareasBD.ejecutar(task);
    }

    @FXML
    private void limpiarFiltros() {
        txtBuscar.clear();
        cmbRol.getSelectionModel().selectFirst();
        cargar();
    }

    @FXML
    private void nuevo() {
        abrirFormulario(null);
    }

    @FXML
    private void editar() {
        Usuario sel = tabla.getSelectionModel().getSelectedItem();
        if (sel != null) abrirFormulario(sel);
    }

    @FXML
    private void restablecerPassword() {
        Usuario sel = tabla.getSelectionModel().getSelectedItem();
        if (sel == null) return;

        Optional<String> nueva = pedirPassword(sel.username());
        if (nueva.isEmpty()) return;

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                service.cambiarPassword(sel.id(), nueva.get());
                return null;
            }
        };
        task.setOnSucceeded(ev -> {
            Alert a = new Alert(AlertType.INFORMATION, "La contraseña de " + sel.username() + " fue actualizada.");
            a.setHeaderText("Contraseña actualizada");
            a.initOwner(tabla.getScene().getWindow());
            estilizar(a, false);
            a.showAndWait();
        });
        task.setOnFailed(ev -> error("No se pudo cambiar la contraseña", task.getException()));
        TareasBD.ejecutar(task);
    }

    @FXML
    private void eliminar() {
        Usuario sel = tabla.getSelectionModel().getSelectedItem();
        if (sel == null) return;

        Alert conf = new Alert(AlertType.CONFIRMATION,
                "¿Eliminar la cuenta de " + sel.username() + "?\nNo se puede deshacer. "
              + "Si solo quieres quitarle el acceso, usa Editar y márcala como inactiva.",
                ButtonType.YES, ButtonType.NO);
        conf.setHeaderText("Eliminar usuario");
        conf.initOwner(tabla.getScene().getWindow());
        estilizar(conf, true);
        if (conf.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;

        String actual = SesionActual.getUsername();
        Task<Boolean> task = new Task<>() {
            @Override protected Boolean call() throws Exception {
                return service.eliminar(sel.id(), actual);
            }
        };
        task.setOnSucceeded(ev -> {
            cargar();
            Alert a = new Alert(AlertType.INFORMATION, task.getValue()
                    ? "La cuenta fue eliminada."
                    : "La cuenta fue eliminada. Su registro de empleado se conserva porque tiene historial "
                    + "(asignaciones, equipos o mantenimientos).");
            a.setHeaderText("Usuario eliminado");
            a.initOwner(tabla.getScene().getWindow());
            estilizar(a, false);
            a.showAndWait();
        });
        task.setOnFailed(ev -> { cargar(); error("No se pudo eliminar el usuario", task.getException()); });
        TareasBD.ejecutar(task);
    }

    private Optional<String> pedirPassword(String usuario) {
        Dialog<String> d = new Dialog<>();
        d.initOwner(tabla.getScene().getWindow());
        d.setTitle("Restablecer contraseña");
        d.setHeaderText("Nueva contraseña para " + usuario);

        // Cada campo tiene versión oculta (PasswordField) y visible (TextField), sincronizadas
        PasswordField p1 = new PasswordField();
        p1.setPromptText("Mínimo 8 caracteres");
        TextField v1 = new TextField();
        v1.setPromptText("Mínimo 8 caracteres");
        PasswordField p2 = new PasswordField();
        p2.setPromptText("Repite la contraseña");
        TextField v2 = new TextField();
        v2.setPromptText("Repite la contraseña");
        v1.textProperty().bindBidirectional(p1.textProperty());
        v2.textProperty().bindBidirectional(p2.textProperty());

        // Espacio a la derecha del primer campo para que el texto no quede bajo el ojito
        p1.setStyle("-fx-padding: 9 44 9 12;");
        v1.setStyle("-fx-padding: 9 44 9 12;");

        // Ojito del login: un solo botón controla los dos campos
        SimpleBooleanProperty ver = new SimpleBooleanProperty(false);
        Region icono = new Region();
        icono.getStyleClass().add("icon-eye");
        Button ojo = new Button();
        ojo.setGraphic(icono);
        ojo.getStyleClass().add("btn-eye");
        ojo.setFocusTraversable(false);
        ojo.setOnAction(e -> ver.set(!ver.get()));
        ver.addListener((o, antes, ahora) -> {
            if (ahora) ojo.getStyleClass().add("btn-eye-on");
            else ojo.getStyleClass().remove("btn-eye-on");
        });

        for (PasswordField p : new PasswordField[]{p1, p2}) {
            p.visibleProperty().bind(ver.not());
            p.managedProperty().bind(ver.not());
        }
        for (TextField v : new TextField[]{v1, v2}) {
            v.visibleProperty().bind(ver);
            v.managedProperty().bind(ver);
        }

        StackPane campo1 = new StackPane(p1, v1, ojo);
        StackPane.setAlignment(ojo, Pos.CENTER_RIGHT);
        StackPane.setMargin(ojo, new Insets(0, 6, 0, 0));
        StackPane campo2 = new StackPane(p2, v2);

        Label lblErr = new Label();
        lblErr.getStyleClass().add("error-label");
        lblErr.setWrapText(true);

        VBox box = new VBox(10, campo1, campo2, lblErr);
        box.getStyleClass().add("form-scroll");
        d.getDialogPane().setContent(box);
        d.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        estilizar(d, false);
        ((Button) d.getDialogPane().lookupButton(ButtonType.OK)).setText("Guardar");
        ((Button) d.getDialogPane().lookupButton(ButtonType.CANCEL)).setText("Cancelar");

        Button ok = (Button) d.getDialogPane().lookupButton(ButtonType.OK);
        ok.addEventFilter(ActionEvent.ACTION, ev -> {
            if (!p1.getText().equals(p2.getText())) {
                lblErr.setText("Las contraseñas no coinciden.");
                ev.consume();
            } else if (p1.getText().length() < 8) {
                lblErr.setText("Debe tener al menos 8 caracteres.");
                ev.consume();
            }
        });
        d.setResultConverter(bt -> bt == ButtonType.OK ? p1.getText() : null);
        return d.showAndWait();
    }

    private void abrirFormulario(Usuario usuario) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource(FORM_FXML));
            Parent root = loader.load();
            UsuarioFormController form = loader.getController();
            form.setUsuario(usuario);

            Stage dialogo = new Stage();
            dialogo.initModality(Modality.APPLICATION_MODAL);
            dialogo.initOwner(tabla.getScene().getWindow());
            dialogo.setTitle(usuario == null ? "Nuevo usuario" : "Editar usuario");
            dialogo.setScene(new Scene(root));
            dialogo.showAndWait();

            if (form.seGuardo()) cargar();
        } catch (Exception ex) {
            error("No se pudo abrir el formulario", ex);
        }
    }

    /** Estilo de la app para cualquier Dialog/Alert. Con peligro=true el botón de confirmar va en rosa/rojo. */
    private void estilizar(Dialog<?> d, boolean peligro) {
        var pane = d.getDialogPane();
        pane.getStylesheets().add(getClass().getResource(CSS).toExternalForm());
        pane.getStyleClass().add("form-dialog");
        d.setGraphic(null);
        for (ButtonType t : pane.getButtonTypes()) {
            Button b = (Button) pane.lookupButton(t);
            if (b == null) continue;
            boolean secundario = t == ButtonType.NO || t.getButtonData().isCancelButton();
            b.getStyleClass().add(secundario ? "btn-secundario" : (peligro ? "btn-peligro" : "btn-primario"));
        }
    }

    private void error(String mensaje, Throwable t) {
        String detalle = (t == null) ? mensaje : ManejadorErrores.mensajeParaUsuario(t);
        Platform.runLater(() -> {
            Alert a = new Alert(AlertType.ERROR, detalle);
            a.setHeaderText(mensaje);
            estilizar(a, false);
            a.showAndWait();
        });
    }
}