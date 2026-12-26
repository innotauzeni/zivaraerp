# Zivara

An e-learning platform for schools, colleges, training companies and independent teachers, built for Zimbabwe and usable anywhere. It covers everything from ECD to tertiary and professional courses.

- **Courses**: video, articles, quizzes and exams, interactive activities built in the app, SCORM 1.2 / 2004, xAPI and cmi5 packages, embedded tools, assignments, gradebook, certificates
- **Teaching tools**: Detailed Lesson Plans and Schemes of Work (PDF), whiteboard and screen recording, live classes, flashcards, Kids zone
- **Selling**: paid courses, coins, organisation seats and subscriptions, a tutor marketplace with "name your price", payment gateways (EcoCash and ZimSwitch via iVeri/OPPWA, Paynow, Stripe, PayPal, or any gateway through the custom form), USD and ZWG
- **Many schools, one installation**: each school gets its own address, database, branding, email and file storage
- **Connections**: LTI 1.3 (Moodle, Canvas, Blackboard, Brightspace; outside tools such as Turnitin), a built-in xAPI learning record store, webhooks and no-code connectors

## Documentation

- [User manual, with pictures](docs/manual/README.md): learners, teachers, administrators and the system owner
- [Testing LTI 1.3, xAPI and cmi5](docs/testing-lti-xapi.md): with Moodle, outside tools and an outside LRS
- [Sample xAPI and cmi5 packages](docs/samples/)

## Running it

Requirements: Java 25+, Node 22+, MySQL 8.

1. Copy `.env.example` to `.env` and fill in the database, sign-in secret and the first administrator and system owner accounts.
2. API (port 8082): `./mvnw spring-boot:run`, with the `.env` values loaded into the environment.
3. Web app (port 4300): `cd frontend && npm install && npx ng serve --port 4300`
4. Optional demo data: `node scripts/seed/masarakufa-seed.mjs`, then `masarakufa-engagement.mjs` and `masarakufa-interactive.mjs` from the same folder.

To run it on Windows IIS, see [`deploy/iis/Deploy-Zivara.ps1`](deploy/iis/Deploy-Zivara.ps1); the steps are at the top of the script.
