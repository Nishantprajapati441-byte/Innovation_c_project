package com.carejourney.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Editable public contact and WhatsApp settings stored as a single database row (id = 1).
 */
@Entity
@Table(name = "site_settings")
public class SiteSetting {

    @Id
    private Long id = 1L;

    @Column(name = "whatsapp_number", nullable = false, length = 40)
    private String whatsappNumber = "+919800000000";

    @Column(name = "support_email", nullable = false, length = 160)
    private String supportEmail = "care@carejourney.in";

    @Column(name = "support_phone", length = 40)
    private String supportPhone = "+91 11 4000 0000";

    @Column(name = "office_address", length = 300)
    private String officeAddress = "New Delhi, India";

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getWhatsappNumber() {
        return whatsappNumber;
    }

    public void setWhatsappNumber(String whatsappNumber) {
        this.whatsappNumber = whatsappNumber;
    }

    public String getSupportEmail() {
        return supportEmail;
    }

    public void setSupportEmail(String supportEmail) {
        this.supportEmail = supportEmail;
    }

    public String getSupportPhone() {
        return supportPhone;
    }

    public void setSupportPhone(String supportPhone) {
        this.supportPhone = supportPhone;
    }

    public String getOfficeAddress() {
        return officeAddress;
    }

    public void setOfficeAddress(String officeAddress) {
        this.officeAddress = officeAddress;
    }
}
