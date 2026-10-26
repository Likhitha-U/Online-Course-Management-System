OCMS FRONTEND INSTALLATION

Copy index.html, login.html, register.html, courses.html, dashboard.html, style.css,
and app.js into your Spring Boot project at:
src/main/resources/static/

Keep your existing Java backend unchanged. Run Spring Boot and open:
http://localhost:8080/

Features connected to reviewed endpoints:
- Student/instructor signup
- HTTP Basic sign-in
- Browse/search courses and enroll
- Student history, progress updates, profile update
- Instructor course creation, content links, performance
- Admin course create/update/delete (requires an existing ROLE_ADMIN account)
- Responsive styling

Important:
- The dashboard role selector only changes which UI is shown. It does NOT grant roles.
  Spring Security still enforces permissions.
- Backend Enrollment.course is marked @JsonIgnore in the code reviewed, so the student
  history page shows enrollment IDs rather than course titles until the API returns course
  details in a DTO or response.
- The backend currently uses HTTP Basic rather than a token login API. This is a simple
  coursework demo; do not deploy it publicly as-is.
- Actual PDF/video upload and due-date reminders are not included yet.
- If you serve these files from a separate port instead of Spring Boot, configure CORS
  and change fetch URLs in app.js to your backend URL.
