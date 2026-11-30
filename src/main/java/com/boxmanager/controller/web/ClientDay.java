package com.boxmanager.controller.web;

import java.time.LocalDate;
import java.util.List;

/** One column of the client's weekly schedule. */
record ClientDay(LocalDate date, List<ClientSession> sessions) {
}
