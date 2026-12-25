-- Instructor Studio: whiteboard + screen/camera recorder
INSERT INTO system_modules (section_module_id, name, slugname, icon, description, access_name, sort_order, is_active)
SELECT s.id, 'Studio', 'instructor/studio', 'clapperboard', 'Whiteboard and screen recorder', 'courses.view_own', 2, 1
FROM section_modules s WHERE s.name = 'Teaching';

INSERT INTO role_menus (role_id, system_module_id)
SELECT r.id, m.id FROM roles r JOIN system_modules m ON m.slugname = 'instructor/studio' WHERE r.name IN ('ADMIN', 'INSTRUCTOR');
