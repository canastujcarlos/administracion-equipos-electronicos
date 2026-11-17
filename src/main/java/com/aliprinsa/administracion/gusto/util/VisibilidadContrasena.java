package main.java.com.aliprinsa.administracion.gusto.util;

import javafx.scene.control.Button;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Region;

public final class VisibilidadContrasena {

    private static final String CLASE_ACTIVO = "btn-eye-on";

    private VisibilidadContrasena() {
    }

    public static void configurar(PasswordField campoOculto, TextField campoVisible, Button boton) {
        campoVisible.textProperty().bindBidirectional(campoOculto.textProperty());
        campoVisible.setPromptText(campoOculto.getPromptText());

        Region icono = new Region();
        icono.getStyleClass().add("icon-eye");
        boton.setGraphic(icono);
        boton.setText("");
        boton.setTooltip(new Tooltip("Mostrar contraseña"));

        boton.setOnAction(e -> {
            boolean mostrar = !campoVisible.isVisible();

            campoVisible.setVisible(mostrar);
            campoVisible.setManaged(mostrar);
            campoOculto.setVisible(!mostrar);
            campoOculto.setManaged(!mostrar);

            if (mostrar) {
                if (!boton.getStyleClass().contains(CLASE_ACTIVO)) {
                    boton.getStyleClass().add(CLASE_ACTIVO);
                }
            } else {
                boton.getStyleClass().remove(CLASE_ACTIVO);
            }
            boton.getTooltip().setText(mostrar ? "Ocultar contraseña" : "Mostrar contraseña");

            TextField activo = mostrar ? campoVisible : campoOculto;
            activo.requestFocus();
            activo.positionCaret(activo.getLength());
        });
    }
}