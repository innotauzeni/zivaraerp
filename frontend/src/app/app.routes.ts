import { Routes } from '@angular/router';
import { authGuard, guestGuard } from './core/guards';
import { ShellComponent } from './layout/shell.component';

/** `data.permissions` = any-of; the paths match the menu slugnames served by /menus/me. */
const p = (...permissions: string[]) => ({ canActivate: [authGuard], data: { permissions } });

export const routes: Routes = [
  { path: 'login', canActivate: [guestGuard], loadComponent: () => import('./features/auth/auth-page').then(m => m.AuthPage), data: { mode: 'login' } },
  { path: 'register', canActivate: [guestGuard], loadComponent: () => import('./features/auth/auth-page').then(m => m.AuthPage), data: { mode: 'register' } },
  { path: 'forgot-password', loadComponent: () => import('./features/auth/password-reset-page').then(m => m.PasswordResetPage), data: { mode: 'forgot' } },
  { path: 'reset-password', loadComponent: () => import('./features/auth/password-reset-page').then(m => m.PasswordResetPage), data: { mode: 'reset' } },
  { path: 'acting-as', loadComponent: () => import('./features/auth/acting-as-page').then(m => m.ActingAsPage) },
  { path: 'lti-landing', loadComponent: () => import('./features/lti/lti-landing-page').then(m => m.LtiLandingPage) },
  { path: 'lti-deeplink', loadComponent: () => import('./features/lti/lti-deeplink-page').then(m => m.LtiDeeplinkPage) },
  { path: 'verify/:code', loadComponent: () => import('./features/learning/certificates-page').then(m => m.VerifyPage) },
  // public landing page (own header/footer, outside the app shell)
  { path: '', pathMatch: 'full', loadComponent: () => import('./features/landing/landing-page').then(m => m.LandingPage) },
  {
    path: '',
    component: ShellComponent,
    children: [
      { path: 'instructors/:id', loadComponent: () => import('./features/catalog/instructor-page').then(m => m.InstructorPage) },
      { path: 'reels', loadComponent: () => import('./features/reels/reels-page').then(m => m.ReelsPage) },
      { path: 'assess/:id', canActivate: [authGuard], loadComponent: () => import('./features/learning/assessment-page').then(m => m.AssessmentPage) },
      { path: 'certificates', ...p('learning.view'), loadComponent: () => import('./features/learning/certificates-page').then(m => m.CertificatesPage) },
      { path: 'instructor/assessments', ...p('courses.view_own'), loadComponent: () => import('./features/instructor/assessment-list.component').then(m => m.AssessmentsPage) },
      { path: 'instructor/assessments/:id', ...p('courses.edit', 'courses.manage_all'), loadComponent: () => import('./features/instructor/assessment-editor-page').then(m => m.AssessmentEditorPage) },
      { path: 'instructor/reels', ...p('reels.create'), loadComponent: () => import('./features/reels/my-reels-page').then(m => m.MyReelsPage) },
      { path: 'integrations/webhooks', ...p('integrations.manage'), loadComponent: () => import('./features/integrations/webhooks-page').then(m => m.WebhooksPage) },
      { path: 'integrations/deliveries', ...p('integrations.manage'), loadComponent: () => import('./features/integrations/deliveries-page').then(m => m.DeliveriesPage) },
      { path: 'integrations/connectors', ...p('integrations.manage'), loadComponent: () => import('./features/integrations/connectors-page').then(m => m.ConnectorsPage) },
      { path: 'integrations/connectors/flows/new', ...p('integrations.manage'), loadComponent: () => import('./features/integrations/flow-editor-page').then(m => m.FlowEditorPage) },
      { path: 'integrations/connectors/flows/:id', ...p('integrations.manage'), loadComponent: () => import('./features/integrations/flow-editor-page').then(m => m.FlowEditorPage) },
      { path: 'integrations/runs', ...p('integrations.manage'), loadComponent: () => import('./features/integrations/runs-page').then(m => m.RunsPage) },
      { path: 'notifications', canActivate: [authGuard], loadComponent: () => import('./features/notifications/notifications-page').then(m => m.NotificationsPage) },
      { path: 'wishlist', ...p('learning.view'), loadComponent: () => import('./features/catalog/wishlist-page').then(m => m.WishlistPage) },
      { path: 'instructor/studio', ...p('courses.view_own', 'courses.manage_all'), loadComponent: () => import('./features/studio/studio-page').then(m => m.StudioPage) },
      { path: 'instructor/questions', ...p('courses.view_own', 'courses.manage_all'), loadComponent: () => import('./features/instructor/questions-page').then(m => m.QuestionsPage) },
      { path: 'tutors', loadComponent: () => import('./features/tutors/tutors-page').then(m => m.TutorsPage) },
      { path: 'tutor', canActivate: [authGuard], loadComponent: () => import('./features/tutors/tutor-dashboard-page').then(m => m.TutorDashboardPage) },
      { path: 'live', canActivate: [authGuard], loadComponent: () => import('./features/live/live-page').then(m => m.LivePage) },
      { path: 'wallet', canActivate: [authGuard], loadComponent: () => import('./features/coins/wallet-page').then(m => m.WalletPage) },
      { path: 'instructor/lesson-plans', ...p('plans.create'), loadComponent: () => import('./features/planning/lesson-plans-page').then(m => m.LessonPlansPage) },
      { path: 'admin/lesson-plans', canActivate: [authGuard], data: { permissions: ['plans.review'], review: true }, loadComponent: () => import('./features/planning/lesson-plans-page').then(m => m.LessonPlansPage) },
      { path: 'admin/revenue', ...p('coins.manage'), loadComponent: () => import('./features/coins/revenue-page').then(m => m.RevenuePage) },
      { path: 'flashcards', ...p('learning.view', 'courses.view_own'), loadComponent: () => import('./features/flashcards/flashcards-page').then(m => m.FlashcardsPage) },
      { path: 'instructor/flashcards', canActivate: [authGuard], data: { permissions: ['courses.view_own', 'courses.manage_all'], teaching: true }, loadComponent: () => import('./features/flashcards/flashcards-page').then(m => m.FlashcardsPage) },
      { path: 'kids', ...p('learning.view'), loadComponent: () => import('./features/kids/kids-page').then(m => m.KidsPage) },
      { path: 'assignments', ...p('learning.view'), loadComponent: () => import('./features/learning/assignments-page').then(m => m.AssignmentsPage) },
      { path: 'grades', ...p('learning.view'), loadComponent: () => import('./features/learning/grades-page').then(m => m.GradesPage) },
      { path: 'instructor/assignments', ...p('courses.view_own', 'courses.manage_all'), loadComponent: () => import('./features/instructor/assignments-page').then(m => m.InstructorAssignmentsPage) },
      { path: 'parent/children', ...p('children.view'), loadComponent: () => import('./features/parent/children-page').then(m => m.ChildrenPage) },
      { path: 'profile', canActivate: [authGuard], loadComponent: () => import('./features/account/profile-page').then(m => m.ProfilePage) },

      // public catalog
      { path: 'courses', loadComponent: () => import('./features/catalog/catalog-page').then(m => m.CatalogPage) },
      { path: 'courses/:id', loadComponent: () => import('./features/catalog/course-detail-page').then(m => m.CourseDetailPage) },

      // everyone signed in
      { path: 'dashboard', canActivate: [authGuard], loadComponent: () => import('./features/dashboard/dashboard-page').then(m => m.DashboardPage) },

      // learner
      { path: 'my-learning', ...p('learning.view'), loadComponent: () => import('./features/learning/my-learning-page').then(m => m.MyLearningPage) },
      { path: 'learn/:id', canActivate: [authGuard], loadComponent: () => import('./features/learning/player-page').then(m => m.PlayerPage) },
      { path: 'cart', ...p('learning.view'), loadComponent: () => import('./features/checkout/cart-page').then(m => m.CartPage) },
      { path: 'checkout/return', canActivate: [authGuard], loadComponent: () => import('./features/checkout/order-status-page').then(m => m.OrderStatusPage) },
      { path: 'purchases', ...p('learning.view'), loadComponent: () => import('./features/checkout/orders-page').then(m => m.OrdersPage), data: { permissions: ['learning.view'], scope: 'mine' } },

      // organisations (any signed-in user; organisation roles are checked by the API)
      { path: 'organizations', canActivate: [authGuard], loadComponent: () => import('./features/organizations/organizations-page').then(m => m.OrganizationsPage) },
      { path: 'organizations/:id', canActivate: [authGuard], loadComponent: () => import('./features/organizations/organization-page').then(m => m.OrganizationPage) },

      // instructor
      { path: 'instructor/courses', ...p('courses.view_own'), loadComponent: () => import('./features/instructor/my-courses-page').then(m => m.MyCoursesPage) },
      { path: 'instructor/courses/new', ...p('courses.create'), loadComponent: () => import('./features/instructor/course-editor-page').then(m => m.CourseEditorPage) },
      { path: 'instructor/interactive/:lessonId', ...p('courses.edit', 'courses.manage_all'), loadComponent: () => import('./features/instructor/interactive-builder-page').then(m => m.InteractiveBuilderPage) },
      { path: 'instructor/courses/:id', ...p('courses.edit', 'courses.manage_all'), loadComponent: () => import('./features/instructor/course-editor-page').then(m => m.CourseEditorPage) },
      { path: 'instructor/coupons', ...p('coupons.manage_own'), loadComponent: () => import('./features/commerce/coupons-page').then(m => m.CouponsPage) },
      { path: 'instructor/earnings', ...p('earnings.view_own'), loadComponent: () => import('./features/instructor/earnings-page').then(m => m.EarningsPage) },

      // admin
      { path: 'admin/users', ...p('users.view'), loadComponent: () => import('./features/admin/users-page').then(m => m.UsersPage) },
      { path: 'admin/users/:id', ...p('users.view'), loadComponent: () => import('./features/admin/user-detail-page').then(m => m.UserDetailPage) },
      { path: 'admin/roles', ...p('roles.manage'), loadComponent: () => import('./features/admin/roles-page').then(m => m.RolesPage) },
      { path: 'admin/categories', ...p('categories.manage'), loadComponent: () => import('./features/admin/categories-page').then(m => m.CategoriesPage) },
      { path: 'admin/courses', ...p('courses.manage_all'), loadComponent: () => import('./features/admin/admin-courses-page').then(m => m.AdminCoursesPage) },
      { path: 'admin/menus', ...p('menus.manage'), loadComponent: () => import('./features/admin/menus-page').then(m => m.MenusPage) },
      { path: 'admin/orders', ...p('orders.view'), loadComponent: () => import('./features/checkout/orders-page').then(m => m.OrdersPage), data: { permissions: ['orders.view'], scope: 'all' } },
      { path: 'admin/coupons', ...p('coupons.manage_all'), loadComponent: () => import('./features/commerce/coupons-page').then(m => m.CouponsPage) },
      { path: 'admin/organizations', ...p('organizations.manage'), loadComponent: () => import('./features/admin/admin-organizations-page').then(m => m.AdminOrganizationsPage) },
      { path: 'admin/schools', ...p('platform.manage'), loadComponent: () => import('./features/admin/schools-page').then(m => m.SchoolsPage) },
      { path: 'admin/lti', ...p('integrations.manage'), loadComponent: () => import('./features/lti/lti-admin-page').then(m => m.LtiAdminPage) },
      { path: 'admin/storage', ...p('settings.manage'), loadComponent: () => import('./features/admin/storage-page').then(m => m.StoragePage) },
      { path: 'admin/branding', ...p('settings.manage'), loadComponent: () => import('./features/admin/branding-page').then(m => m.BrandingPage) },
      { path: 'admin/payment-gateways', ...p('payments.manage'), loadComponent: () => import('./features/admin/payment-gateways-page').then(m => m.PaymentGatewaysPage) },
      { path: 'admin/payouts', ...p('payouts.manage'), loadComponent: () => import('./features/admin/payouts-page').then(m => m.PayoutsPage) },

      { path: '**', loadComponent: () => import('./features/not-found-page').then(m => m.NotFoundPage) },
    ],
  },
];
