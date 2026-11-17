package main.java.com.aliprinsa.administracion.gusto.controller;

import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import main.java.com.aliprinsa.administracion.gusto.dto.request.LoginDTORequest;
import main.java.com.aliprinsa.administracion.gusto.dto.response.LoginDTOResponse;
import main.java.com.aliprinsa.administracion.gusto.service.AuthService;
import main.java.com.aliprinsa.administracion.gusto.util.ManejadorErrores;
import main.java.com.aliprinsa.administracion.gusto.util.SceneManager;
import main.java.com.aliprinsa.administracion.gusto.util.SesionActual;
import main.java.com.aliprinsa.administracion.gusto.util.TareasBD;
import main.java.com.aliprinsa.administracion.gusto.util.VisibilidadContrasena;

public class LoginController {

    private final AuthService authService;
    private final SceneManager sceneManager;

    @FXML private TextField txtFieldEmail;
    @FXML private PasswordField txtFieldPassword;
    @FXML private Label lblError;
    @FXML private Button btnIniciarSesion;
    @FXML private TextField txtFieldPasswordVisible;
    @FXML private Button btnVerPassword;

    public LoginController(AuthService authService, SceneManager sceneManager) {
        this.authService = authService;
        this.sceneManager = sceneManager;
    }
    
    @FXML
   private void initialize() {
    VisibilidadContrasena.configurar(txtFieldPassword, txtFieldPasswordVisible, btnVerPassword);
   }

    @FXML
    private void handleLogin() {
        ocultarError();

        String correo = txtFieldEmail.getText();
        String password = txtFieldPassword.getText();

        if (correo.isBlank() || password.isEmpty()) {
            mostrarError("Ingresa tu correo y contraseña.");
            return;
        }

        btnIniciarSesion.setDisable(true);
        Task<LoginDTOResponse> task = new Task<>() {
            @Override protected LoginDTOResponse call() throws Exception {
                return authService.login(new LoginDTORequest(correo, password));
            }
        };
        task.setOnSucceeded(ev -> {
            try {
                LoginDTOResponse response = task.getValue();
                // Orden: nombre, apellido, rol, correo (el correo va al final)
                SesionActual.iniciar(response.getNombre(), response.getApellido(),
                        response.getRol(), correo.trim().toLowerCase());
                txtFieldPassword.clear();
                sceneManager.showMainView();
            } catch (Exception e) {
                mostrarError(ManejadorErrores.mensajeParaUsuario(e));
            } finally {
                btnIniciarSesion.setDisable(false);
            }
        });
        task.setOnFailed(ev -> {
            mostrarError(ManejadorErrores.mensajeParaUsuario(task.getException()));
            btnIniciarSesion.setDisable(false);
        });
        TareasBD.ejecutar(task);
    }

    @FXML
    private void handleIrARegistro() {
        try {
            sceneManager.showRegistroView();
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