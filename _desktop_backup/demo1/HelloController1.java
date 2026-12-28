package com.example.demo1;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.TextArea;
import javafx.scene.layout.GridPane;
import javafx.scene.text.Text;
import javafx.stage.Stage;

import java.io.IOException;
import java.sql.SQLException;
import java.util.Map;

public class HelloController1 {

    @FXML
    private Button button;
    @FXML
    private Button button1;
    @FXML
    private Button button11;

    @FXML
    private ChoiceBox<String> cb_c_d;

    @FXML
    private DatePicker dp;

    @FXML
    private GridPane gp;

    @FXML
    private GridPane gp1;

    @FXML
    private GridPane gp11;

    @FXML
    private Text m1;

    @FXML
    private TextArea ta11;

    @FXML
    private Text text;

    @FXML
    private Text text1;

    @FXML
    void initialize() throws SQLException {
    StaticsBase sb = new StaticsBase();
        ObservableList<String> observableList = FXCollections.observableArrayList();
        observableList.add("0");observableList.add("1");observableList.add("2");observableList.add("3");observableList.add("4");observableList.add("5");;observableList.add("-1");
        cb_c_d.setItems(observableList);
        cb_c_d.setValue("0");


        button.setOnAction(event -> {
            /*if(dp.getValue() != null && !ta11.getText().equals("")){*/
                Map<Integer,Matches> f = sb.setAutoMatches1(ta11,dp, Integer.parseInt(cb_c_d.getValue()));
                sb.setStartGP(gp,f,text1);



            /*  }*/
        });
        button1.setOnAction(event -> {
            /*FXMLLoader loader = new FXMLLoader();
            loader.setLocation(getClass().getResource("hello-view2.fxml"));

            try {
                loader.load();
            } catch (IOException e) {
                e.printStackTrace();
            }

            Parent root = loader.getRoot();
            Stage stage = new Stage();
            stage.setResizable(false);
            stage.setScene(new Scene(root));
            stage.show();*/
            try {
                sb.startR(gp);
            } catch (SQLException e) {
                throw new RuntimeException(e);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            try {
                sb.prognoz(text1.getText(), gp);
            } catch (IOException e) {
                throw new RuntimeException(e);
            } catch (SQLException e) {
                throw new RuntimeException(e);
            }
        });
        button11.setOnAction(event -> {

            FXMLLoader loader = new FXMLLoader();
            loader.setLocation(getClass().getResource("hello-view2.fxml"));

            try {
                loader.load();
            } catch (IOException e) {
                e.printStackTrace();
            }

            Parent root = loader.getRoot();
            Stage stage = new Stage();
            stage.setResizable(false);
            stage.setScene(new Scene(root));
            stage.show();
        });

    }

}