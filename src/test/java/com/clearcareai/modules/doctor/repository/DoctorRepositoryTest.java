package com.clearcareai.modules.doctor.repository;

import com.clearcareai.modules.auth.entity.User;
import com.clearcareai.modules.auth.repository.UserRepository;
import com.clearcareai.modules.doctor.entity.Doctor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@ActiveProfiles("test")
class DoctorRepositoryTest {

    @Autowired
    private DoctorRepository doctorRepository;

    @Autowired
    private UserRepository userRepository;

    private User priya;
    private User anu;

    @BeforeEach
    void setUp() {
        priya = saveUser("priya@example.com", "Priya", "Patel");
        anu = saveUser("anu@example.com", "Anu", "Sharma");
    }

    private User saveUser(String email, String firstName, String lastName) {
        User user = User.builder()
                .email(email)
                .password("$2a$10$fakehashfakehashfakehashfakehashfakehashfake")
                .firstName(firstName)
                .lastName(lastName)
                .phone("9876543211")
                .role(User.Role.ROLE_DOCTOR)
                .build();
        return userRepository.save(user);
    }

    // note: isAvailable is NOT set here - @Builder.Default must supply it
    private Doctor buildDoctor(User user, String specialization) {
        return Doctor.builder()
                .user(user)
                .specialization(specialization)
                .qualification("MBBS, MD " + specialization)
                .experienceYears(8)
                .consultationFee(new BigDecimal("500.00"))
                .bio("Experienced " + specialization + " specialist")
                .build();
    }

    @Test
    void save_assignsAnIdAndTimestamps_andDefaultsIsAvailableToTrue() {
        Doctor saved = doctorRepository.save(buildDoctor(priya, "Cardiology"));

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isNotNull();
        // this assertion is the @Builder.Default trap, pinned
        assertThat(saved.getIsAvailable()).isTrue();
    }

    // proves precision = 10, scale = 2 reached the schema.
    // isEqualByComparingTo, NOT isEqualTo: BigDecimal.equals compares scale
    @Test
    void theConsultationFee_roundTripsWithTwoDecimalPlaces() {
        Doctor doctor = buildDoctor(priya, "Cardiology");
        doctor.setConsultationFee(new BigDecimal("499.50"));

        Doctor saved = doctorRepository.saveAndFlush(doctor);
        Doctor reloaded = doctorRepository.findById(saved.getId()).get();

        assertThat(reloaded.getConsultationFee()).isEqualByComparingTo("499.50");
        assertThat(reloaded.getConsultationFee().scale()).isEqualTo(2);
    }

    @Test
    void findByUserId_returnsTheProfile_whenOneExists() {
        doctorRepository.save(buildDoctor(priya, "Cardiology"));

        Optional<Doctor> found = doctorRepository.findByUserId(priya.getId());

        assertThat(found).isPresent();
        assertThat(found.get().getSpecialization()).isEqualTo("Cardiology");
    }

    // the D4 case, same as the patient module's
    @Test
    void findByUserId_returnsEmpty_whenTheUserHasNoProfile() {
        Optional<Doctor> found = doctorRepository.findByUserId(priya.getId());

        assertThat(found).isEmpty();
    }

    // proves unique = true on the join column reached the schema
    @Test
    void aSecondProfileForTheSameUser_isRejectedByTheDatabase() {
        doctorRepository.saveAndFlush(buildDoctor(priya, "Cardiology"));

        Doctor duplicate = buildDoctor(priya, "Dermatology");

        assertThatThrownBy(() -> doctorRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // "cardio" is a partial term in the WRONG case - Containing + IgnoreCase
    @Test
    void findBySpecialization_matchesAPartialTermIgnoringCase() {
        doctorRepository.save(buildDoctor(priya, "Cardiology"));
        doctorRepository.save(buildDoctor(anu, "Dermatology"));

        Page<Doctor> page = doctorRepository
                .findBySpecializationContainingIgnoreCase("CARDIO", PageRequest.of(0, 10));

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent().get(0).getSpecialization()).isEqualTo("Cardiology");
    }

    // pages are ZERO-based: page 0 is the first one
    @Test
    void theSpecializationFilter_paginates() {
        doctorRepository.save(buildDoctor(priya, "Cardiology"));
        doctorRepository.save(buildDoctor(anu, "Cardiology"));

        Pageable firstPageOfOne = PageRequest.of(0, 1);
        Page<Doctor> page = doctorRepository
                .findBySpecializationContainingIgnoreCase("Cardiology", firstPageOfOne);

        assertThat(page.getContent()).hasSize(1);      // one row on this page
        assertThat(page.getTotalElements()).isEqualTo(2);  // two rows in total
        assertThat(page.getTotalPages()).isEqualTo(2);
        assertThat(page.getNumber()).isEqualTo(0);
        assertThat(page.isLast()).isFalse();
    }

    // ===== D5 =====

    @Test
    void searchDoctors_findsByLastName() {
        doctorRepository.save(buildDoctor(priya, "Cardiology"));
        doctorRepository.save(buildDoctor(anu, "Dermatology"));

        Page<Doctor> page = doctorRepository.searchDoctors("sharma", PageRequest.of(0, 10));

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent().get(0).getUser().getLastName()).isEqualTo("Sharma");
    }

    @Test
    void searchDoctors_alsoFindsBySpecialization() {
        doctorRepository.save(buildDoctor(priya, "Cardiology"));
        doctorRepository.save(buildDoctor(anu, "Dermatology"));

        Page<Doctor> page = doctorRepository.searchDoctors("derma", PageRequest.of(0, 10));

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent().get(0).getSpecialization()).isEqualTo("Dermatology");
    }

    // THE test for D5. no single column contains "anu sharma" - only the
    // concatenated full name does. this is the clause that justifies the query.
    @Test
    void searchDoctors_findsByTheConcatenatedFullName() {
        doctorRepository.save(buildDoctor(priya, "Cardiology"));
        doctorRepository.save(buildDoctor(anu, "Dermatology"));

        Page<Doctor> page = doctorRepository.searchDoctors("anu sharma", PageRequest.of(0, 10));

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent().get(0).getUser().getEmail()).isEqualTo("anu@example.com");
    }

    // D4: a search that matches nothing is an EMPTY PAGE, not an exception
    // and not null. this is the rule the whole project follows.
    @Test
    void searchDoctors_returnsAnEmptyPage_whenNothingMatches() {
        doctorRepository.save(buildDoctor(priya, "Cardiology"));

        Page<Doctor> page = doctorRepository.searchDoctors("zzzznotadoctor", PageRequest.of(0, 10));

        assertThat(page).isNotNull();
        assertThat(page.getContent()).isEmpty();
        assertThat(page.getTotalElements()).isZero();
        assertThat(page.getTotalPages()).isZero();
    }
}