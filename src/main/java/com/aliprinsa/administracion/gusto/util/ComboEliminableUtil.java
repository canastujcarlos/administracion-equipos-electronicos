package main.java.com.aliprinsa.administracion.gusto.util;

import java.util.List;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;

/** Agrega una "x" que aparece al pasar el mouse sobre cada ítem del popup de un ComboBox editable,
 *  para poder eliminar ese elemento del catálogo (igual que el buscador de Google). */
public final class ComboEliminableUtil {

    private ComboEliminableUtil() {}

    @FunctionalInterface
    public interface AccionEliminar {
        /** Debe mostrar su propia confirmación; si el usuario confirma y se elimina bien, llamar a alExito.run(). */
        void eliminar(Catalogo item, Runnable alExito);
    }

            public static void aplicar(ComboBox<String> combo, List<Catalogo> catalogo, AccionEliminar accion) {
        combo.setCellFactory(lv -> new ListCell<>() {
            private final Label lbl = new Label();
            private final Button btnEliminar = new Button("✕");
            private final Region spacer = new Region();
            private final HBox caja = new HBox(lbl, spacer, btnEliminar);

            {
                getStyleClass().add("celda-combo-eliminable");
                HBox.setHgrow(spacer, Priority.ALWAYS);
                caja.setAlignment(Pos.CENTER_LEFT);
                btnEliminar.getStyleClass().add("btn-eliminar-combo");
                btnEliminar.setVisible(false);
                caja.setOnMouseEntered(e -> btnEliminar.setVisible(true));
                caja.setOnMouseExited(e -> btnEliminar.setVisible(false));

                btnEliminar.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED, e -> {
                    e.consume();
                    String nombre = lbl.getText();
                    catalogo.stream().filter(c -> c.nombre().equals(nombre)).findFirst().ifPresent(item ->
                        accion.eliminar(item, () -> {
                            getListView().getItems().remove(nombre);
                            catalogo.remove(item);
                        })
                    );
                });
            }

            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                } else {
                    lbl.setText(item);
                    setText(null);
                    setGraphic(caja);
                }
            }
        });
    }
}