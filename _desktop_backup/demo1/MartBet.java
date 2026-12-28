package com.example.demo1;

import java.sql.Date;

public record MartBet(Date date, String comanda, String sopernik, String liga, String sezon,
                      String stavka, int shag, double summa, String itog, double pribyl) {
}
