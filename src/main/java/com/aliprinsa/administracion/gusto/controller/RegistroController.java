package main.java.com.aliprinsa.administracion.gusto.controller;

import java.util.List;
import java.util.Locale;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.util.StringConverter;
import main.java.com.aliprinsa.administracion.gusto.model.Departamento;
import main.java.com.aliprinsa.administracion.gusto.service.AuthService;
import main.java.com.aliprinsa.administracion.gusto.util.ManejadorErrores;
import main.java.com.aliprinsa.administracion.gusto.util.SceneManager;
import main.java.com.aliprinsa.administracion.gusto.util.TareasBD;
import main.java.com.aliprinsa.administracion.gusto.util.VisibilidadContrasena;

public class RegistroController {

    private final AuthService authService;
    private final SceneManager sceneManager;

    @FXML private TextField txtNombres;
    @FXML private TextField txtApellidos;
    @FXML private TextField txtCorreo;
    @FXML private ComboBox<Departamento> cmbDepartamento;
    @FXML private PasswordField txtPassword;
    @FXML private PasswordField txtConfirmPassword;
    @FXML private Label lblError;
    @FXML private Button btnRegistrar;
    
    @FXML private TextField txtPasswordVisible;
    @FXML private TextField txtConfirmPasswordVisible;
    @FXML private Button btnVerPassword;
    @FXML private Button btnVerConfirmPassword;

    // La factory del SceneManager usa este constructor
    public RegistroController(AuthService authService, SceneManager sceneManager) {
        this.authService = authService;
        this.sceneManager = sceneManager;
    }

    @FXML
    private void initialize() {
       VisibilidadContrasena.configurar(txtPassword, txtPasswordVisible, btnVerPassword);
       VisibilidadContrasena.configurar(txtConfirmPassword, txtConfirmPasswordVisible, btnVerConfirmPassword);
        cmbDepartamento.setConverter(new StringConverter<>() {
            @Override public String toString(Departamento d) {
                return d == null ? "" : d.getNombre();
            }
            @Override public Departamento fromString(String s) {
                return null;
            }
        });

        Task<List<Departamento>> task = new Task<>() {
            @Override protected List<Departamento> call() throws Exception {
                return authService.listarDepartamentos();
            }
        };
        task.setOnSucceeded(ev -> cmbDepartamento.getItems().setAll(task.getValue()));
        task.setOnFailed(ev -> mostrarError(ManejadorErrores.mensajeParaUsuario(task.getException())));
        TareasBD.ejecutar(task);
    }

    @FXML
    private void handleRegistro() {
        ocultarError();

        String nombres = txtNombres.getText().trim();
        String apellidos = txtApellidos.getText().trim();
        String correo = txtCorreo.getText().trim();
        Departamento departamento = cmbDepartamento.getValue();
        String password = txtPassword.getText();
        String confirm = txtConfirmPassword.getText();

        // Solo lo propio de la pantalla; las reglas (correo, largo de clave...) las valida AuthService
        if (nombres.isEmpty() || apellidos.isEmpty() || correo.isEmpty()
                || departamento == null || password.isEmpty() || confirm.isEmpty()) {
            mostrarError("Completa todos los campos.");
            return;
        }
        if (!password.equals(confirm)) {
            mostrarError("Las contraseñas no coinciden.");
            return;
        }

        btnRegistrar.setDisable(true);
        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                authService.registrar(nombres, apellidos, correo, departamento.getId(), password);
                return null;
            }
        };
        task.setOnSucceeded(ev -> {
            btnRegistrar.setDisable(false);
             sceneManager.showAlertInfo("Registro exitoso", "Cuenta pendiente de aprobación",
                    "Tu cuenta fue creada y queda pendiente de aprobación. "
                  + "Un administrador debe activarla antes de que puedas iniciar sesión.",
                    Alert.AlertType.INFORMATION);
            handleVolver();
        });
        task.setOnFailed(ev -> {
            mostrarError(ManejadorErrores.mensajeParaUsuario(task.getException()));
            btnRegistrar.setDisable(false);
        });
        TareasBD.ejecutar(task);
    }

    @FXML
    private void handleVolver() {
        try {
            sceneManager.showLoginView();
        } catch (Exception e) {
            mostrarError(ManejadorErrores.mensajeParaUsuario(e));
        }
    }

    private void mostrarError(String mensaje) {
        lblError.setText(mensaje);
        lblError.setVisible(true);
        lblError.setManaged(true);
    }

    private void ocultarError() {
        lblError.setVisible(false);
        lblError.setManaged(false);
    }
}