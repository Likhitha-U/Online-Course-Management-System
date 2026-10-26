package com.example.ocms;

import jakarta.persistence.*;
import lombok.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ApplicationEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.*;
import org.springframework.dao.DataIntegrityViolationException;
import com.fasterxml.jackson.annotation.JsonIgnore;
import java.security.Principal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
@SpringBootApplication
@EnableAsync
public class OcmsApplication {
    public static void main(String[] args) {
        SpringApplication.run(OcmsApplication.class, args);
    }
}

// ==========================================
// 1. DATA MODELS & ENUMS
// ==========================================
enum ERole { ROLE_STUDENT, ROLE_INSTRUCTOR, ROLE_ADMIN }
enum ContentType { VIDEO, PDF, QUIZ }
enum EnrollmentStatus { ONGOING, COMPLETED }

@Entity @Table(name = "users") @Data @NoArgsConstructor @AllArgsConstructor
class User {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(unique = true, nullable = false) private String email;
    @Column(nullable = false)
    @Setter
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String password;
    private String name;
    private String contact;
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_roles", joinColumns = @JoinColumn(name = "user_id"))
    @Enumerated(EnumType.STRING)
    private Set<ERole> roles = new HashSet<>();
}

@Entity @Table(name = "courses") @Data @NoArgsConstructor @AllArgsConstructor
class Course {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false) private String title;
    private String description;
    private String category;
    @ManyToOne @JoinColumn(name = "instructor_id") private User instructor;
    @OneToMany(mappedBy = "course", cascade = CascadeType.ALL) private List<CourseContent> contents = new ArrayList<>();
}

@Entity @Table(name = "course_contents") @Data @NoArgsConstructor @AllArgsConstructor
class CourseContent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    private String title;
    @Enumerated(EnumType.STRING) private ContentType type;
    private String fileUrl;
    @ManyToOne @JoinColumn(name = "course_id") @JsonIgnore private Course course;
}

@Entity
@Table(name = "enrollments")
@Data
@NoArgsConstructor
@AllArgsConstructor
class Enrollment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "student_id")
    private User student;

    @ManyToOne
    @JoinColumn(name = "course_id")
    @JsonIgnoreProperties({"contents", "instructor"})
    private Course course;

    private LocalDateTime enrollmentDate = LocalDateTime.now();

    @Enumerated(EnumType.STRING)
    private EnrollmentStatus status = EnrollmentStatus.ONGOING;

    private Integer progressPercentage = 0;
}

// ==========================================
// 2. REPOSITORIES
// ==========================================
interface UserRepository extends JpaRepository<User, Long> { Optional<User> findByEmail(String email); }
interface CourseRepository extends JpaRepository<Course, Long> { List<Course> findByInstructorId(Long id); }
interface CourseContentRepository
        extends JpaRepository<CourseContent, Long> {
}
interface EnrollmentRepository extends JpaRepository<Enrollment, Long> {

    List<Enrollment> findByStudentId(Long id);

    List<Enrollment> findByCourseId(Long id);

    boolean existsByStudentIdAndCourseId(Long studentId, Long courseId);

    List<Enrollment> findByCourseIdAndCourseInstructorId(
            Long courseId, Long instructorId);
}

// ==========================================
// 3. SECURITY CONFIGURATION
// ==========================================
@Configuration
@EnableMethodSecurity

class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http) throws Exception {

        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session ->
                        session.sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/",
                                "/index.html",
                                "/login.html",
                                "/register.html",
                                "/courses.html",
                                "/dashboard.html",
                                "/style.css",
                                "/app.js",
                                "/favicon.ico",
                                "/api/auth/**",
                                "/api/courses/browse",
                                "/error"
                        ).permitAll()
                        .anyRequest().authenticated()

                )
                .httpBasic(
                        org.springframework.security.config.Customizer.withDefaults()
                );

        return http.build();
    }
}


@Service
class CustomUserDetailsService implements UserDetailsService {
    @Autowired private UserRepository userRepository;
    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        User user = userRepository.findByEmail(email).orElseThrow(() -> new UsernameNotFoundException("Not found"));
        return new org.springframework.security.core.userdetails.User(user.getEmail(), user.getPassword(),
                user.getRoles().stream().map(r -> new SimpleGrantedAuthority(r.name())).collect(Collectors.toList()));
    }
}

// ==========================================
// 4. NOTIFICATION MODULE (Async Events)
// ==========================================
class OCMSEvent extends ApplicationEvent {
    @Getter private final String message;
    public OCMSEvent(Object source, String message) { super(source); this.message = message; }
}

@Component
class NotificationService {
    @Async @EventListener
    public void handleNotification(OCMSEvent event) {
        System.out.println("[NOTIFICATION ALERT]: " + event.getMessage());
    }
}

// ==========================================
// 5. SERVICE MODULES (Business Logic)
// ==========================================
@Service
class AppService {
    @Autowired private UserRepository userRepo;
    @Autowired private CourseRepository courseRepo;
    @Autowired private EnrollmentRepository enrollRepo;
    @Autowired private PasswordEncoder encoder;
    @Autowired private ApplicationEventPublisher publisher;
    @Autowired private CourseContentRepository contentRepo;


    public User registerUser(User user) {
        user.setPassword(encoder.encode(user.getPassword()));
        return userRepo.save(user);
    }

    public Course createCourse(Course course, String instructorEmail) {
        User currentUser = userRepo.findByEmail(instructorEmail)
                .orElseThrow(() ->
                        new IllegalArgumentException("User not found"));

        if (currentUser.getRoles().contains(ERole.ROLE_ADMIN)) {
            if (course.getInstructor() == null
                    || course.getInstructor().getId() == null) {
                throw new IllegalArgumentException(
                        "Admin must provide an instructor ID");
            }

            User instructor = userRepo.findById(
                            course.getInstructor().getId())
                    .orElseThrow(() ->
                            new IllegalArgumentException("Instructor not found"));

            if (!instructor.getRoles().contains(ERole.ROLE_INSTRUCTOR)) {
                throw new IllegalArgumentException(
                        "Selected user is not an instructor");
            }

            course.setInstructor(instructor);
        } else {
            course.setInstructor(currentUser);
        }

        Course saved = courseRepo.save(course);

        publisher.publishEvent(new OCMSEvent(
                this, "New Course added: " + saved.getTitle()));

        return saved;
    }

    public CourseContent addCourseContent(
            Long courseId,
            CourseContent content,
            String instructorEmail) {

        Course course = courseRepo.findById(courseId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Course not found"));

        if (!course.getInstructor().getEmail()
                .equals(instructorEmail)) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "You cannot add content to another instructor's course");
        }

        if (content.getTitle() == null || content.getTitle().isBlank()) {
            throw new IllegalArgumentException("Content title is required");
        }

        if (content.getType() == null) {
            throw new IllegalArgumentException(
                    "Content type must be VIDEO, PDF, or QUIZ");
        }

        content.setCourse(course);

        return contentRepo.save(content);
    }

    public List<CourseContent> getCourseContent(Long courseId) {
        if (!courseRepo.existsById(courseId)) {
            throw new IllegalArgumentException("Course not found");
        }

        return contentRepo.findAll()
                .stream()
                .filter(content ->
                        content.getCourse() != null
                                && content.getCourse().getId().equals(courseId))
                .toList();
    }


    public CourseContent updateCourseContent(
            Long contentId,
            CourseContent updatedContent,
            String instructorEmail) {

        CourseContent content = contentRepo.findById(contentId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Content not found"));

        Course course = content.getCourse();

        if (course == null
                || course.getInstructor() == null
                || !course.getInstructor().getEmail()
                .equals(instructorEmail)) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "You cannot edit content in another instructor's course");
        }

        if (updatedContent.getTitle() == null
                || updatedContent.getTitle().isBlank()) {
            throw new IllegalArgumentException("Content title is required");
        }

        if (updatedContent.getType() == null) {
            throw new IllegalArgumentException(
                    "Content type must be VIDEO, PDF, or QUIZ");
        }

        content.setTitle(updatedContent.getTitle().trim());
        content.setType(updatedContent.getType());
        content.setFileUrl(updatedContent.getFileUrl());

        return contentRepo.save(content);
    }
    public User getUserByEmail(String email) {
        return userRepo.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
    }

    public List<Course> getCoursesByInstructor(Long instructorId) {
        return courseRepo.findByInstructorId(instructorId);
    }
    public void deleteCourseContent(
            Long contentId,
            String instructorEmail) {

        CourseContent content = contentRepo.findById(contentId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Content not found"));

        Course course = content.getCourse();

        if (course == null
                || course.getInstructor() == null
                || !course.getInstructor().getEmail()
                .equals(instructorEmail)) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "You cannot delete content in another instructor's course");
        }

        contentRepo.delete(content);
    }

    public Course updateCourse(
            Long courseId,
            Course updatedCourse,
            String instructorEmail) {

        Course course = courseRepo.findById(courseId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Course not found"));

        if (!isAdmin(instructorEmail)
                && !course.getInstructor().getEmail().equals(instructorEmail)) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "You cannot edit another instructor's course");
        }
        if (updatedCourse.getTitle() == null
                || updatedCourse.getTitle().isBlank()) {
            throw new IllegalArgumentException(
                    "Course title is required");
        }

        course.setTitle(updatedCourse.getTitle().trim());
        course.setDescription(updatedCourse.getDescription());
        course.setCategory(updatedCourse.getCategory());

        Course updated = courseRepo.save(course);

        publisher.publishEvent(new OCMSEvent(
                this,
                "Course updated: " + updated.getTitle()
        ));

        return updated;
    }

    public void deleteCourse(Long courseId, String instructorEmail) {

        Course course = courseRepo.findById(courseId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Course not found"));
        if (!isAdmin(instructorEmail)
                && !course.getInstructor().getEmail().equals(instructorEmail)) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "You cannot delete another instructor's course");
        }

        if (!enrollRepo.findByCourseId(courseId).isEmpty()) {
            throw new IllegalArgumentException(
                    "Cannot delete a course that has student enrollments");
        }

        courseRepo.delete(course);
    }


    public Enrollment enrollStudent(Long courseId, String studentEmail) {

        User student = userRepo.findByEmail(studentEmail)
                .orElseThrow(() ->
                        new IllegalArgumentException("Student not found"));

        Course course = courseRepo.findById(courseId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Course not found"));

        boolean alreadyEnrolled =
                enrollRepo.existsByStudentIdAndCourseId(
                        student.getId(), course.getId());

        if (alreadyEnrolled) {
            throw new IllegalArgumentException(
                    "You are already enrolled in this course");
        }

        Enrollment enrollment = new Enrollment();
        enrollment.setStudent(student);
        enrollment.setCourse(course);

        Enrollment saved = enrollRepo.save(enrollment);

        publisher.publishEvent(new OCMSEvent(
                this,
                student.getName() + " enrolled in " + course.getTitle()));

        return saved;
    }

    public Enrollment updateProgress(
            Long enrollmentId,
            Integer progress,
            String studentEmail) {

        if (progress == null || progress < 0 || progress > 100) {
            throw new IllegalArgumentException(
                    "Progress must be between 0 and 100"
            );
        }

        Enrollment enrollment = enrollRepo.findById(enrollmentId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Enrollment not found"));

        if (!enrollment.getStudent().getEmail().equals(studentEmail)) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "You cannot update another student's progress"
            );
        }

        enrollment.setProgressPercentage(progress);

        if (progress == 100) {
            enrollment.setStatus(EnrollmentStatus.COMPLETED);
        } else {
            enrollment.setStatus(EnrollmentStatus.ONGOING);
        }

        return enrollRepo.save(enrollment);
    }

    public List<Course> getAllCourses() { return courseRepo.findAll(); }


    public User updateStudentProfile(
            String currentEmail,
            String name,
            String newEmail,
            String contact) {

        User student = userRepo.findByEmail(currentEmail)
                .orElseThrow(() ->
                        new IllegalArgumentException("Student not found"));

        if (name == null || name.isBlank()
                || newEmail == null || newEmail.isBlank()) {
            throw new IllegalArgumentException(
                    "Name and email are required");
        }

        String normalizedEmail = newEmail.trim();

        if (!currentEmail.equalsIgnoreCase(normalizedEmail)
                && userRepo.findByEmail(normalizedEmail).isPresent()) {
            throw new IllegalArgumentException(
                    "This email is already registered");
        }

        student.setName(name.trim());
        student.setEmail(normalizedEmail);
        student.setContact(contact);

        return userRepo.save(student);
    }

    public List<Enrollment> getStudentHistory(String email) {
        User student = userRepo.findByEmail(email).orElseThrow();
        return enrollRepo.findByStudentId(student.getId());
    }
    public List<Enrollment> getCompletedCourses(String email) {
        User student = userRepo.findByEmail(email)
                .orElseThrow(() ->
                        new IllegalArgumentException("Student not found"));

        return enrollRepo.findByStudentId(student.getId())
                .stream()
                .filter(e -> e.getStatus() == EnrollmentStatus.COMPLETED)
                .collect(Collectors.toList());
    }
    public List<Enrollment> getInstructorPerformance(String email) {
        User instructor = userRepo.findByEmail(email).orElseThrow();
        List<Course> courses = courseRepo.findByInstructorId(instructor.getId());
        List<Enrollment> enrollments = new ArrayList<>();
        for (Course c : courses) { enrollments.addAll(enrollRepo.findByCourseId(c.getId())); }
        return enrollments;
    }
    public List<Enrollment> getStudentsForCourse(
            Long courseId, String instructorEmail) {

        User instructor = userRepo.findByEmail(instructorEmail)
                .orElseThrow(() ->
                        new IllegalArgumentException("Instructor not found"));

        Course course = courseRepo.findById(courseId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Course not found"));

        if (!course.getInstructor().getId().equals(instructor.getId())) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "You cannot view students in another instructor's course");
        }

        return enrollRepo.findByCourseId(courseId);
    }


    private boolean isAdmin(String email) {
        User user = userRepo.findByEmail(email)
                .orElseThrow(() ->
                        new IllegalArgumentException("User not found"));

        return user.getRoles().contains(ERole.ROLE_ADMIN);
    }

}

// ==========================================
// 6. CONTROLLER CONTROLS (REST Endpoints)
// ==========================================
@RestController
@RequestMapping("/api/auth")
class AuthController {

    @Autowired
    private AppService service;


    @PostMapping("/signup")
    public ResponseEntity<?> register(@RequestBody User user) {
        try {
            User newUser = new User();
            newUser.setName(user.getName());
            newUser.setEmail(user.getEmail());
            newUser.setContact(user.getContact());
            newUser.setPassword(user.getPassword());
            newUser.setRoles(Collections.singleton(ERole.ROLE_STUDENT));

            User savedUser = service.registerUser(newUser);

            return ResponseEntity.ok(Map.of(
                    "message", "Registration successful",
                    "id", savedUser.getId(),
                    "name", savedUser.getName(),
                    "email", savedUser.getEmail(),
                    "role", "ROLE_STUDENT"
            ));

        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.status(409).body(Map.of(
                    "message", "This email is already registered"
            ));
        }
    }

    @PostMapping("/signup/instructor")
    public ResponseEntity<?> registerInstructor(@RequestBody User user) {
        try {
            User newUser = new User();
            newUser.setName(user.getName());
            newUser.setEmail(user.getEmail());
            newUser.setContact(user.getContact());
            newUser.setPassword(user.getPassword());

            newUser.setRoles(Collections.singleton(ERole.ROLE_INSTRUCTOR));

            User savedUser = service.registerUser(newUser);

            return ResponseEntity.ok(Map.of(
                    "message", "Instructor registration successful",
                    "id", savedUser.getId(),
                    "name", savedUser.getName(),
                    "email", savedUser.getEmail(),
                    "role", "ROLE_INSTRUCTOR"
            ));

        } catch (DataIntegrityViolationException e) {
            return ResponseEntity.status(409).body(Map.of(
                    "message", "This email is already registered"
            ));
        }
    }


}

@RestController @RequestMapping("/api/courses")
class CourseController {
    @Autowired private AppService service;
    @PostMapping("/create")@PreAuthorize("hasAnyRole('INSTRUCTOR', 'ADMIN')")
    public ResponseEntity<Course> create(@RequestBody Course course, Principal principal) { return ResponseEntity.ok(service.createCourse(course, principal.getName())); }
    @GetMapping("/browse")
    public ResponseEntity<List<Course>> browse() {
        return ResponseEntity.ok(service.getAllCourses());
    }

    @PostMapping("/{courseId}/content")
    @PreAuthorize("hasRole('INSTRUCTOR')")
    public ResponseEntity<CourseContent> addContent(
            @PathVariable Long courseId,
            @RequestBody CourseContent content,
            Principal principal) {

        return ResponseEntity.ok(
                service.addCourseContent(
                        courseId, content, principal.getName()));
    }

    @GetMapping("/{courseId}/content")
    public ResponseEntity<List<CourseContent>> getCourseContent(
            @PathVariable Long courseId) {
        return ResponseEntity.ok(service.getCourseContent(courseId));
    }

    @GetMapping("/my-courses")
    @PreAuthorize("hasRole('INSTRUCTOR')")
    public ResponseEntity<List<Course>> myCourses(Principal principal) {
        User instructor = service.getUserByEmail(principal.getName());
        return ResponseEntity.ok(
                service.getCoursesByInstructor(instructor.getId())
        );
    }
    @PutMapping("/content/{contentId}")
    @PreAuthorize("hasRole('INSTRUCTOR')")
    public ResponseEntity<CourseContent> updateContent(
            @PathVariable Long contentId,
            @RequestBody CourseContent content,
            Principal principal) {

        return ResponseEntity.ok(
                service.updateCourseContent(
                        contentId, content, principal.getName()));
    }

    @DeleteMapping("/content/{contentId}")
    @PreAuthorize("hasRole('INSTRUCTOR')")
    public ResponseEntity<?> deleteContent(
            @PathVariable Long contentId,
            Principal principal) {

        service.deleteCourseContent(contentId, principal.getName());

        return ResponseEntity.ok(
                Map.of("message", "Course content deleted successfully"));
    }

    @PutMapping("/update/{id}")
    @PreAuthorize("hasAnyRole('INSTRUCTOR', 'ADMIN')")
    public ResponseEntity<Course> update(
            @PathVariable Long id,
            @RequestBody Course course,
            Principal principal) {

        return ResponseEntity.ok(
                service.updateCourse(id, course, principal.getName()));
    }

    @DeleteMapping("/delete/{id}")
    @PreAuthorize("hasAnyRole('INSTRUCTOR', 'ADMIN')")
    public ResponseEntity<?> delete(
            @PathVariable Long id,
            Principal principal) {

        service.deleteCourse(id, principal.getName());

        return ResponseEntity.ok(
                Map.of("message", "Course deleted successfully"));
    }


}

@RestController @RequestMapping("/api/student")
class StudentController {
    @Autowired private AppService service;

    @PostMapping("/enroll/{courseId}") @PreAuthorize("hasRole('STUDENT')")
    public ResponseEntity<Enrollment> enroll(@PathVariable Long courseId, Principal principal) {
        return ResponseEntity.ok(service.enrollStudent(courseId, principal.getName()));
    }


    @PutMapping("/progress/{id}")
    @PreAuthorize("hasRole('STUDENT')")
    public ResponseEntity<Enrollment> progress(
            @PathVariable Long id,
            @RequestParam Integer progress,
            Principal principal) {

        return ResponseEntity.ok(
                service.updateProgress(id, progress, principal.getName())
        );
    }

    @PutMapping("/profile")
    @PreAuthorize("hasRole('STUDENT')")
    public ResponseEntity<?> updateProfile(
            @RequestBody Map<String, String> request,
            Principal principal) {

        User updated = service.updateStudentProfile(
                principal.getName(),
                request.get("name"),
                request.get("email"),
                request.get("contact"));

        return ResponseEntity.ok(Map.of(
                "message", "Profile updated successfully",
                "id", updated.getId(),
                "name", updated.getName(),
                "email", updated.getEmail(),
                "contact", updated.getContact() == null
                        ? "" : updated.getContact()
        ));
    }

    @GetMapping("/history") @PreAuthorize("hasRole('STUDENT')")
    public ResponseEntity<List<Enrollment>> history(Principal principal) {
        return ResponseEntity.ok(service.getStudentHistory(principal.getName()));
    }

    @GetMapping("/completed-courses")
    @PreAuthorize("hasRole('STUDENT')")
    public ResponseEntity<List<Enrollment>> completedCourses(
            Principal principal) {
        return ResponseEntity.ok(
                service.getCompletedCourses(principal.getName()));
    }
}

@RestController @RequestMapping("/api/instructor")
class InstructorController {
    @Autowired private AppService service;

    @GetMapping("/performance") @PreAuthorize("hasRole('INSTRUCTOR')")
    public ResponseEntity<List<Enrollment>> performance(Principal principal) {
        return ResponseEntity.ok(service.getInstructorPerformance(principal.getName()));
    }

    @GetMapping("/courses/{courseId}/students")
    @PreAuthorize("hasRole('INSTRUCTOR')")
    public ResponseEntity<List<Enrollment>> getCourseStudents(
            @PathVariable Long courseId,
            Principal principal) {

        return ResponseEntity.ok(
                service.getStudentsForCourse(
                        courseId, principal.getName()));
    }
}

