package com.clearcareai.modules.doctor.entity;

import java.time.LocalDateTime;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import com.clearcareai.modules.auth.entity.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data 
@AllArgsConstructor 
@NoArgsConstructor
@Builder 
@Entity 
@Table (name="doctor")
public class Doctor {
    @Id 
    @GeneratedValue (strategy = GenerationType.IDENTITY)
    private Long id;
    @OneToOne(fetch = FetchType.LAZY) 
    @JoinColumn (name="user_id",nullable = false,unique = true)
    private User user;
    @Column (nullable = false,length = 100)
    private String specialization;
    @Column(nullable = false,length = 200) 
    private String qualification;
    @Column (name="experience_years",nullable = false)
    private Integer experienceYears;
    @Column (name="consultation_fee",nullable = false,precision = 10,scale = 2)
    private java.math.BigDecimal consultationFee;
    @Column (columnDefinition = "text")
    private String bio;
    @Builder.Default
    @Column (name="is_available")
    private Boolean isAvailable=true;
    @CreationTimestamp 
    @Column (name="created_at",updatable = false)
    private LocalDateTime createdAt;
    @UpdateTimestamp 
    @Column (name="updated_at")
    private LocalDateTime updatedAt;


    
}
