package com.boxmanager.model;

/**
 * The roles of BoxManager. A person's role comes from their class ({@link Person#getRole()}), and the user
 * also picks it on the login page. Permissions are enforced in the service layer.
 */
public enum Role {
    CLIENT("Client"),
    RECEPTIONIST("Receptionist"),
    HYROX_COACH("HYROX coach"),
    STRENGTH_COACH("Strength coach"),
    FINANCE("Finance"),
    SYS_ADMIN("Administrator");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    /** Name shown on the login page and in the menu, e.g. "HYROX coach". */
    public String getLabel() {
        return label;
    }
}
