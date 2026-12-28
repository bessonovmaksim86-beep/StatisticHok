package com.example.demo1;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.text.Text;


import java.io.File;
import java.io.IOException;
import java.sql.SQLException;
import java.util.Map;

import javafx.stage.Stage;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.select.Elements;

public class HelloController {

    @FXML
    private Button button;

    @FXML
    private Button button1;

    @FXML
    private Button button11;

    @FXML
    private Button button2;
    @FXML
    private Button button3;

    @FXML
    private ChoiceBox<String> cb;

    @FXML
    private GridPane gp;
    @FXML
    private GridPane gp1;
    @FXML
    private Text m1;
    @FXML
    private Button button4;
    @FXML
    private TextArea ta11;
    @FXML
    private DatePicker dp;
    @FXML
    private Text text;
    @FXML
    private Text text1;
    @FXML
    private TextArea ta;
    @FXML
    private ChoiceBox<String> cb1;

    @FXML
    private ChoiceBox<String> cb11;
    @FXML
    private ChoiceBox<String> cb111;
    @FXML
    private TextArea ta1;
    @FXML
    private Button buttonMart;      
    @FXML
    private TextArea taMart;        
    @FXML
    private Button buttonStrateg;
    @FXML
    private RadioButton fora;
    @FXML
    private RadioButton total;

    @FXML
    void initialize() throws SQLException {
    StaticsBase sb = new StaticsBase();
        ObservableList<String> observableList = FXCollections.observableArrayList();
            observableList.add("КХЛ");  observableList.add("НХЛ");
        cb.setItems(observableList);
        cb.setValue("КХЛ");
        ObservableList<String> observableList1 = FXCollections.observableArrayList();
        observableList1.add("0.2");  observableList1.add("0.5"); observableList1.add("1");
        cb1.setItems(observableList1);
        ObservableList<String> observableList2 = FXCollections.observableArrayList();
        observableList2.add("-1");observableList2.add("0");observableList2.add("0.5");observableList2.add("1");observableList2.add("1.5");
        cb11.setItems(observableList2);
        ObservableList<String> observableList3 = FXCollections.observableArrayList();
        observableList3.add("Метод1");observableList3.add("Метод2");observableList3.add("Метод3");
        cb111.setItems(observableList3);
        cb111.setValue("Метод1");

      /*  button.setOnAction(event -> {
            try {
                sb.startR(gp,gp1);
            } catch (SQLException e) {
                throw new RuntimeException(e);
            }
        });*/
        button1.setOnAction(event -> {
            sb.newSetMatches1(ta);
            sb.recData();
            ta.setText("");
            text.setText("Занесено " + sb.allmatches.size() + " матчей!");

        });
        button2.setOnAction(event -> {

            sb.deleteP();
            text.setText("Удалено " + sb.povtor + " повторов!");
        });
        button3.setOnAction(event -> {

      /*  Graphic g = new Graphic();
        g.df();*/

        });
        button11.setOnAction(event -> {


                sb.newSetKof(ta1 ,1, text1);


        });
        button4.setOnAction(event -> {
            Stage stage = new Stage();
            FXMLLoader fxmlLoader = new FXMLLoader(HelloApplication.class.getResource("hello-view1.fxml"));
            Scene scene = null;
            try {
                scene = new Scene(fxmlLoader.load(), 1930, 1030);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }


            stage.setTitle("Hello!");
            stage.setScene(scene);
            stage.show();



        });
        buttonMart.setOnAction(event -> {
            taMart.setText(sb.Март(cb.getValue()));
        });
        // отдельное окно со сравнением всех стратегий (Март, Заслон, Качели, Трендовая)
        buttonStrateg.setOnAction(event -> {
            FXMLLoader loader = new FXMLLoader(HelloApplication.class.getResource("hello-view2.fxml"));
            Parent root;
            try {
                root = loader.load();
            } catch (IOException e) {
                e.printStackTrace();
                return;
            }
            Stage stage = new Stage();
            stage.setTitle("Сравнение стратегий");
            stage.setScene(new Scene(root));
            stage.show();
        });
    }

}