package com.mediconnect.entity;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

@Entity
@Table(name = "doctor_profiles", uniqueConstraints = {
        @UniqueConstraint(name = "uq_doctor_profiles_user", columnNames = "user_id")
})
public class DoctorProfile extends AuditedEntity {

    @NotNull
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "specialist_id", nullable = false)
    private Specialist specialist;

    @NotBlank
    @Size(max = 160)
    @Column(name = "full_name", nullable = false, length = 160)
    private String fullName;

    @NotBlank
    @Size(max = 32)
    @Column(name = "phone", nullable = false, length = 32)
    private String phone;

    @NotBlank
    @Size(max = 255)
    @Column(name = "qualification", nullable = false, length = 255)
    private String qualification;

    @NotNull
    @PositiveOrZero
    @Column(name = "experience_years", nullable = false, columnDefinition = "SMALLINT UNSIGNED")
    private Integer experienceYears;

    @PositiveOrZero
    @Digits(integer = 8, fraction = 2)
    @Column(name = "consultation_fee", precision = 10, scale = 2)
    private BigDecimal consultationFee;

    @Column(name = "bio", columnDefinition = "TEXT")
    private String bio;

    @Size(max = 2048)
    @Column(name = "profile_image_url", length = 2048)
    private String profileImageUrl;

    @Column(name = "is_accepting_appointments", nullable = false)
    private boolean acceptingAppointments = true;

    public DoctorProfile() {
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public Specialist getSpecialist() {
        return specialist;
    }

    public void setSpecialist(Specialist specialist) {
        this.specialist = specialist;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getQualification() {
        return qualification;
    }

    public void setQualification(String qualification) {
        this.qualification = qualification;
    }

    public Integer getExperienceYears() {
        return experienceYears;
    }

    public void setExperienceYears(Integer experienceYears) {
        this.experienceYears = experienceYears;
    }

    public BigDecimal getConsultationFee() {
        return consultationFee;
    }

    public void setConsultationFee(BigDecimal consultationFee) {
        this.consultationFee = consultationFee;
    }

    public String getBio() {
        return bio;
    }

    public void setBio(String bio) {
        this.bio = bio;
    }

    public String getProfileImageUrl() {
        return profileImageUrl;
    }

    public void setProfileImageUrl(String profileImageUrl) {
        this.profileImageUrl = profileImageUrl;
    }

    public boolean isAcceptingAppointments() {
        return acceptingAppointments;
    }

    public void setAcceptingAppointments(boolean acceptingAppointments) {
        this.acceptingAppointments = acceptingAppointments;
    }
}
