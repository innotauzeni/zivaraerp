// Types mirroring the Spring Boot API DTOs.

export interface Page<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
}

export type AccountStatus = 'ACTIVE' | 'DISABLED';

export interface User {
  id: number;
  fullName: string;
  email: string;
  roles: string[];
  status: AccountStatus;
  createdAt: string;
  lastLoginAt: string | null;
}

export interface Me {
  user: User;
  permissions: string[];
  avatarUrl: string | null;
}

export interface AuthResponse {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  expiresIn: number;
}

// ---------- menu ----------
export interface Submodule { id: number; moduleId: number; name: string; icon: string; route: string; accessName: string | null; sortOrder: number; active: boolean; }
export interface MenuModule { id: number; sectionModuleId: number; name: string; slugname: string; icon: string; description: string | null; accessName: string | null; sortOrder: number; active: boolean; children: Submodule[]; }
export interface MenuSection { id: number; name: string; color: string; sortOrder: number; status: boolean; children: MenuModule[]; }

// ---------- catalog ----------
export interface Category { id: number; name: string; slug: string; description: string | null; }
export type CourseLevel = 'BEGINNER' | 'INTERMEDIATE' | 'ADVANCED' | 'ALL_LEVELS';
export type CourseStatus = 'DRAFT' | 'PUBLISHED';

export interface Course {
  id: number;
  title: string;
  slug: string;
  description: string;
  price: number;
  level: CourseLevel;
  educationLevel?: string | null;
  classLevel?: string | null;
  featured?: boolean;
  status: CourseStatus;
  thumbnailUrl: string | null;
  category: Category;
  instructor: { id: number; fullName: string };
  students: number;
  rating: number | null;
  ratingCount: number;
  createdAt: string;
  updatedAt: string;
}

export interface CourseRequest { title: string; description: string; price: number; level: CourseLevel; categoryId: number | null; educationLevel?: string | null; classLevel?: string | null; }

export type LessonType = 'VIDEO' | 'ARTICLE' | 'QUIZ' | 'SCORM' | 'EMBED' | 'LTI' | 'INTERACTIVE';
export interface Lesson {
  id: number; sectionId: number; title: string; type: LessonType; preview: boolean;
  durationSeconds: number; sortOrder: number; hasVideo: boolean; unlocked: boolean;
  videoUrl: string | null; content: string | null; completed: boolean | null; positionSeconds: number | null;
  resources: ResourceView[]; assessmentId: number | null;
  captionsUrl?: string | null;
}
export interface CurriculumSection { id: number; title: string; sortOrder: number; lessonCount: number; durationSeconds: number; lessons: Lesson[]; }
export interface Curriculum {
  courseId: number; enrolled: boolean; sectionCount: number; lessonCount: number; durationSeconds: number;
  completedLessons: number | null; progressPercent: number | null; sections: CurriculumSection[];
}
export interface LessonRequest { title: string; type: LessonType; content: string | null; preview: boolean; durationSeconds: number | null; }

// ---------- learning ----------
export interface Progress { completedLessons: number; totalLessons: number; percent: number; }
export interface Enrollment {
  id: number;
  course: { id: number; title: string; slug: string; thumbnailUrl: string | null; instructorName: string };
  source: 'FREE' | 'PURCHASE' | 'GRANT' | 'ORGANIZATION' | 'SUBSCRIPTION';
  pricePaid: number;
  enrolledAt: string; lastAccessedAt: string | null; completedAt: string | null;
  progress: Progress;
}
export interface EnrollmentStatus { enrolled: boolean; enrollment: Enrollment | null; includedInPlan: string | null; }
export interface LessonProgressResponse { lessonId: number; completed: boolean; positionSeconds: number; courseProgress: Progress; courseCompletedAt: string | null; }
export interface Student { userId: number; fullName: string; email: string; source: string; enrolledAt: string; lastAccessedAt: string | null; completedAt: string | null; progress: Progress; }

// ---------- commerce ----------
export interface CartItem { courseId: number; title: string; slug: string; thumbnailUrl: string | null; instructorName: string; listPrice: number; discount: number; price: number; }
export interface Cart { items: CartItem[]; itemCount: number; currency: string; subtotal: number; discount: number; total: number; couponCode: string | null; couponMessage: string | null; }

export type PaymentMethod = 'WEB' | 'ECOCASH' | 'ONEMONEY' | 'INNBUCKS' | 'TEST' | 'INVOICE' | 'GATEWAY';
export interface PaymentOption { key: string; method: PaymentMethod; gatewayId: number | null; label: string; hint: string; icon: string; requiresPhone: boolean; testMode: boolean; }
export type OrderStatus = 'PENDING' | 'PAID' | 'FAILED' | 'CANCELLED' | 'REFUNDED';
export interface OrderItem { courseId: number | null; title: string; quantity: number; listPrice: number; discount: number; price: number; }
export interface Order {
  reference: string; kind: 'COURSES' | 'SEATS' | 'SUBSCRIPTION'; organizationId: number | null; organizationName: string | null;
  status: OrderStatus; method: PaymentMethod; gatewayName: string | null; currency: string;
  subtotal: number; discountTotal: number; couponCode: string | null; total: number;
  items: OrderItem[]; redirectUrl: string | null; instructions: string | null; failureReason: string | null;
  providerReference: string | null; buyerEmail: string;
  createdAt: string; paidAt: string | null; refundedAt: string | null;
}
export interface CheckoutRequest { method: PaymentMethod; phone?: string | null; courseIds?: number[] | null; couponCode?: string | null; gatewayId?: number | null; }

export type DiscountType = 'PERCENT' | 'FIXED';
export interface Coupon {
  id: number; code: string; discountType: DiscountType; discountValue: number;
  courseId: number | null; courseTitle: string | null; instructorId: number | null; instructorName: string | null;
  scope: 'COURSE' | 'INSTRUCTOR' | 'SITEWIDE'; maxRedemptions: number | null; redemptions: number;
  startsAt: string | null; expiresAt: string | null; active: boolean; status: string; createdAt: string;
}
export interface CouponRequest {
  code: string; discountType: DiscountType; discountValue: number; courseId: number | null;
  maxRedemptions: number | null; startsAt: string | null; expiresAt: string | null; active: boolean;
}

// ---------- earnings ----------
export interface MonthlyPoint { month: string; gross: number; platformFee: number; net: number; }
export interface CourseEarnings { courseId: number | null; title: string; sales: number; net: number; }
export interface EarningsSummary {
  currency: string; sharePercent: number; lifetimeNet: number; availableBalance: number; paidOut: number;
  salesCount: number; monthly: MonthlyPoint[]; byCourse: CourseEarnings[];
}
export interface Earning { id: number; courseTitle: string; type: 'SALE' | 'REFUND_ADJUSTMENT'; gross: number; platformFee: number; net: number; status: 'AVAILABLE' | 'PAID_OUT' | 'REVERSED'; orderReference: string; createdAt: string; }
export interface Payout { id: number; instructorId: number; instructorName: string; amount: number; currency: string; reference: string | null; note: string | null; createdAt: string; }
export interface InstructorBalance { instructorId: number; fullName: string; email: string; availableBalance: number; lifetimeNet: number; paidOut: number; }

// ---------- dashboards ----------
export interface LearnerDashboard {
  enrolledCount: number; inProgressCount: number; completedCount: number; lessonsCompleted: number; learningSeconds: number;
  continueLearning: Enrollment[]; recentOrders: Order[];
}
export interface InstructorDashboard {
  publishedCourses: number; draftCourses: number; totalStudents: number; newStudents30d: number;
  earnings: EarningsSummary;
  topCourses: { courseId: number; title: string; students: number; sales: number; net: number }[];
  recentEnrollments: { studentName: string; courseId: number; courseTitle: string; enrolledAt: string }[];
}
export interface AdminDashboard {
  currency: string; totalUsers: number; newUsers30d: number; usersByRole: Record<string, number>;
  publishedCourses: number; draftCourses: number; totalEnrollments: number;
  paidOrders: number; pendingOrders: number; refundedOrders: number;
  grossRevenue: number; platformRevenue: number; instructorEarnings: number;
  monthlyRevenue: MonthlyPoint[];
  topCourses: { courseId: number; title: string; instructorName: string; sales: number; gross: number }[];
  recentOrders: Order[];
}

// ---------- admin ----------
export interface Role { id: number; name: string; type: string; level: string; description: string | null; }
export interface RoleDetail extends Role { permissionIds: number[]; menuIds: number[]; }
export interface Permission { id: number; name: string; displayName: string; module: string; active: boolean; }

// ---------- organisations ----------
export type OrgType = 'COMPANY' | 'INSTITUTION';
export type OrgRole = 'ADMIN' | 'MEMBER';
export type BillingPeriod = 'MONTHLY' | 'YEARLY';
export interface OrgSummary { id: number; name: string; slug: string; type: OrgType; contactEmail: string; myRole: OrgRole | null; members: number; createdAt: string; }
export interface OrgSubscription {
  id: number; categoryId: number | null; categoryName: string | null; seats: number; seatsUsed: number; period: BillingPeriod;
  amount: number; status: 'PENDING' | 'ACTIVE' | 'CANCELLED'; startsAt: string | null; endsAt: string | null; active: boolean;
  distributedAt: string | null; organizationName: string;
}
export interface OrgDetail { organization: OrgSummary; invited: number; seatsTotal: number; seatsUsed: number; activeSubscription: OrgSubscription | null; }
export interface OrgMember { id: number; userId: number | null; email: string; fullName: string | null; role: OrgRole; status: 'INVITED' | 'ACTIVE'; invitedAt: string; joinedAt: string | null; }
export interface OrgInvitation { memberId: number; organizationId: number; organizationName: string; type: OrgType; role: OrgRole; invitedAt: string; }
export interface SeatLicense { id: number; courseId: number; courseTitle: string; thumbnailUrl: string | null; seatsTotal: number; seatsUsed: number;
  assignees: { userId: number; fullName: string; email: string; assignedAt: string }[]; }
export interface OrgProgressRow { userId: number; fullName: string; email: string; courseId: number; courseTitle: string; source: string;
  enrolledAt: string; lastAccessedAt: string | null; completedAt: string | null; progress: Progress; }
export interface OrgPurchase {
  kind: 'SEATS' | 'SUBSCRIPTION'; items?: { courseId: number; quantity: number }[]; seats?: number | null; period?: BillingPeriod | null;
  categoryId?: number | null; method?: PaymentMethod; phone?: string | null; gatewayId?: number | null;
}
export interface OrgQuote { kind: 'SEATS' | 'SUBSCRIPTION'; description: string; currency: string; subtotal: number; discount: number; total: number;
  lines: { courseId: number | null; title: string; quantity: number; listPrice: number; discount: number; price: number; volumePercent: number }[]; }
export interface DistributionLine { instructorId: number; instructorName: string; gross: number; net: number; }

// ---------- profiles & account ----------
export interface Profile {
  id: number; fullName: string; email: string; headline: string | null; bio: string | null; phone: string | null;
  avatarUrl: string | null; roles: string[]; status: AccountStatus; createdAt: string; lastLoginAt: string | null;
}
export interface Session { id: number; createdAt: string; expiresAt: string; ipAddress: string | null; userAgent: string | null; authMethod: string; }
export interface LoginEvent { id: number; email: string; success: boolean; reason: string | null; ipAddress: string | null; userAgent: string | null; createdAt: string; }
export interface UserDetail {
  profile: Profile;
  stats: { enrollments: number; completed: number; paidOrders: number; totalSpent: number };
  enrollments: Enrollment[]; orders: Order[];
  organizations: { organizationId: number; name: string; role: string; status: string }[];
  recentLogins: LoginEvent[]; activeSessions: number;
}

// ---------- public catalog ----------
export interface HomeData {
  stats: { courses: number; learners: number; instructors: number; categories: number };
  popular: Course[]; newest: Course[]; categories: { category: Category; courses: Course[] }[];
}
export interface InstructorProfile { id: number; fullName: string; headline: string | null; bio: string | null; avatarUrl: string | null;
  students: number; courseCount: number; courses: Course[]; }

// ---------- reviews ----------
export interface Review { id: number; rating: number; comment: string | null; userId: number; userName: string; userAvatarUrl: string | null;
  reply: string | null; repliedAt: string | null; createdAt: string; updatedAt: string; }
export interface ReviewSummary { average: number | null; count: number; distribution: Record<string, number>; mine: Review | null; canReview: boolean; }

// ---------- quizzes & exams ----------
export type AssessmentType = 'QUIZ' | 'EXAM';
export type QuestionType = 'SINGLE' | 'MULTIPLE' | 'TRUE_FALSE';
export interface AssessmentSummary {
  id: number; courseId: number; courseTitle: string; lessonId: number | null; type: AssessmentType; title: string; description: string | null;
  timeLimitMinutes: number | null; passMarkPercent: number; maxAttempts: number | null; shuffleQuestions: boolean; showAnswers: boolean;
  published: boolean; questionCount: number; totalPoints: number; learners: number; averagePercent: number | null; passRate: number | null;
}
export interface AssessmentRequest {
  type: AssessmentType; title: string; description: string | null; timeLimitMinutes: number | null; passMarkPercent: number;
  maxAttempts: number | null; shuffleQuestions: boolean; showAnswers: boolean; published: boolean; lessonId: number | null;
}
export interface OptionView { id: number; text: string; correct: boolean | null; }
export interface QuestionView { id: number; text: string; type: QuestionType; points: number; explanation: string | null; sortOrder: number; options: OptionView[]; }
export interface QuestionRequest { text: string; type: QuestionType; points: number; explanation: string | null; options: { text: string; correct: boolean }[]; }
export interface AssessmentDetail { assessment: AssessmentSummary; questions: QuestionView[]; }
export interface ResultRow { userId: number; fullName: string; email: string; attempts: number; bestPercent: number; bestScore: number; maxPoints: number; passed: boolean; lastSubmittedAt: string | null; }
export interface ImportResult { imported: number; errors: { row: number; message: string }[]; }
export interface LearnerAssessment {
  id: number; courseId: number; courseTitle: string; type: AssessmentType; title: string; description: string | null; timeLimitMinutes: number | null;
  passMarkPercent: number; maxAttempts: number | null; questionCount: number; totalPoints: number; attemptsUsed: number; bestPercent: number | null;
  passed: boolean; inProgressAttemptId: number | null; canStart: boolean;
}
export interface AttemptView { attemptId: number; assessmentId: number; title: string; type: AssessmentType; deadlineAt: string | null; serverNow: string; questions: QuestionView[]; }
export interface ReviewItem { questionId: number; text: string; type: QuestionType; points: number; pointsAwarded: number; correct: boolean;
  selectedOptionIds: number[]; correctOptionIds: number[]; explanation: string | null; options: OptionView[]; }
export interface AttemptResult { attemptId: number; assessmentId: number; title: string; status: 'IN_PROGRESS' | 'SUBMITTED' | 'EXPIRED';
  scorePoints: number; maxPoints: number; percent: number; passed: boolean; passMarkPercent: number; submittedAt: string | null;
  review: ReviewItem[]; certificateCode: string | null; }

// ---------- certificates, resources, reels ----------
export interface CertificateView { code: string; learnerName: string; courseTitle: string; instructorName: string; examPercent: number | null;
  issuedAt: string; courseId: number; verifyUrl: string; }
export interface CertificateStatus { earned: boolean; certificate: CertificateView | null; lessonsRemaining: number; examsToPass: string[]; }
export interface ResourceView { id: number; lessonId: number; title: string; fileName: string; contentType: string; sizeBytes: number; createdAt: string; }
export interface Reel { id: number; caption: string | null; videoUrl: string; durationSeconds: number; views: number; likes: number; likedByMe: boolean;
  author: { id: number; fullName: string; avatarUrl: string | null }; course: { id: number; title: string; thumbnailUrl: string | null } | null; createdAt: string; }

// ---------- notifications, announcements, Q&A ----------
export type NotificationType = 'ENROLLMENT' | 'REVIEW' | 'REVIEW_REPLY' | 'CERTIFICATE' | 'INVITATION' | 'ANNOUNCEMENT'
  | 'QUESTION' | 'ANSWER' | 'ORDER' | 'PAYOUT' | 'SYSTEM';
export interface AppNotification { id: number; type: NotificationType; title: string; body: string | null; link: string | null; read: boolean; createdAt: string; }
export interface Announcement { id: number; courseId: number; title: string; body: string; authorId: number; authorName: string;
  authorAvatarUrl: string | null; createdAt: string; updatedAt: string; }
export interface QaQuestion { id: number; courseId: number; courseTitle: string; lessonId: number | null; lessonTitle: string | null;
  title: string; body: string | null; userId: number; userName: string; userAvatarUrl: string | null; answerCount: number;
  instructorAnswered: boolean; resolved: boolean; createdAt: string; }
export interface QaAnswer { id: number; body: string; userId: number; userName: string; userAvatarUrl: string | null; byInstructor: boolean; createdAt: string; }
export interface QaThread { question: QaQuestion; answers: QaAnswer[]; canModerate: boolean; }
export interface OrgProgressPage { rows: Page<OrgProgressRow>; totalEnrollments: number; completedEnrollments: number; }

// ---------- integrations ----------
export interface WebhookEventInfo { name: string; group: string; documentType: string; description: string; samplePayload: unknown; fields: Record<string, string>; }
export interface WebhookEndpoint { id: number; name: string; url: string; eventType: string; companyId: number | null; companyName: string | null;
  description: string | null; customHeaders: Record<string, string>; active: boolean; secretPreview: string | null;
  lastDeliveryAt: string | null; lastStatus: string | null; createdAt: string; }
export interface WebhookEndpointRequest { name: string; url: string; eventType: string; companyId: number | null; description: string | null;
  customHeaders: Record<string, string>; active: boolean; }
export interface WebhookSecret { secret: string; signatureHeader: string; howToVerify: string; }
export type DeliveryStatus = 'PENDING' | 'SUCCESS' | 'RETRYING' | 'FAILED';
export interface WebhookDelivery { id: number; endpointId: number; endpointName: string; eventType: string; documentType: string; documentId: string | null;
  companyId: number | null; status: DeliveryStatus; attempts: number; responseStatus: number | null; error: string | null; durationMs: number | null;
  nextAttemptAt: string | null; deliveredAt: string | null; createdAt: string; }
export interface WebhookDeliveryDetail { delivery: WebhookDelivery; url: string; requestHeaders: Record<string, string>; payload: string; responseBody: string | null; }
export interface DeliveryStats { success: number; failed: number; retrying: number; pending: number; }

export type AuthType = 'NONE' | 'API_KEY_HEADER' | 'API_KEY_QUERY' | 'BEARER' | 'BASIC';
export interface Connection { id: number; name: string; baseUrl: string; authType: AuthType; authKeyName: string | null; authUsername: string | null;
  secretPreview: string | null; defaultHeaders: Record<string, string>; active: boolean; flowCount: number; createdAt: string; }
export interface ConnectionRequest { name: string; baseUrl: string; authType: AuthType; authKeyName: string | null; authUsername: string | null;
  authSecret: string | null; defaultHeaders: Record<string, string>; active: boolean; }
export type FlowDirection = 'PUSH' | 'PULL';
export type BodyMode = 'MAPPED' | 'ENVELOPE' | 'DOCUMENT' | 'NONE';
export type SourceType = 'FIELD' | 'CONSTANT' | 'TEMPLATE';
export interface MappingRule { target: string; sourceType: SourceType; source: string; transform: string; defaultValue: string | null; }
export interface Flow { id: number; connectionId: number; connectionName: string; name: string; direction: FlowDirection; eventType: string | null;
  httpMethod: string; path: string | null; bodyMode: BodyMode; mapping: MappingRule[]; filterField: string | null; filterValue: string | null;
  recordsPath: string | null; targetEntity: string | null; scheduleMinutes: number | null; sample: unknown; active: boolean;
  lastRunAt: string | null; lastStatus: string | null; nextRunAt: string | null; createdAt: string; }
export interface FlowRequest { connectionId: number | null; name: string; direction: FlowDirection; eventType: string | null; httpMethod: string;
  path: string | null; bodyMode: BodyMode; mapping: MappingRule[]; filterField: string | null; filterValue: string | null; recordsPath: string | null;
  targetEntity: string | null; scheduleMinutes: number | null; sampleJson: string | null; active: boolean; }
export interface CallResult { ok: boolean; status: number; durationMs: number; error: string | null; url: string; json: unknown; body: string | null; arrayPaths: string[]; }
export interface SampleResult { call: CallResult; firstRecord: unknown; recordCount: number; fields: Record<string, string>; }
export interface FlowPreview { source: unknown; output: unknown; renderedPath: string | null; warnings: string[]; missingRequired: string[]; }
export interface PullField { name: string; label: string; required: boolean; hint: string | null; }
export interface ConnectorMetadata { targets: { name: string; label: string; fields: PullField[] }[]; transforms: string[]; authTypes: AuthType[];
  methods: string[]; bodyModes: BodyMode[]; }
export type RunStatus = 'SUCCESS' | 'PARTIAL' | 'FAILED' | 'SKIPPED';
export interface FlowRun { id: number; flowId: number; flowName: string; trigger: string; status: RunStatus; requestMethod: string | null;
  requestUrl: string | null; responseStatus: number | null; recordsTotal: number; recordsOk: number; recordsFailed: number; error: string | null;
  durationMs: number | null; createdAt: string; }
export interface FlowRunDetail { run: FlowRun; requestBody: string | null; responseBody: string | null; preview: unknown[]; }

// ---------- payment gateways (admin) ----------
export type GatewayType = 'STRIPE' | 'PAYPAL' | 'CUSTOM' | 'IVERI' | 'OPPWA';
export type GatewayAudience = 'ALL' | 'PERSONAL' | 'ORGANIZATION';
export interface PaymentGatewayInfo { id: number; code: string; name: string; type: GatewayType; description: string | null; icon: string | null;
  enabled: boolean; testMode: boolean; requiresPhone: boolean; availableFor: GatewayAudience; currencies: string | null; sortOrder: number;
  config: any; secrets: Record<string, string>; webhookUrl: string; orders: number; createdAt: string; }
export interface GatewayPreset { id: string; name: string; type: GatewayType; description: string; icon: string; requiresPhone: boolean;
  currencies: string; secretNames: string[]; config: any; notes: string; docsUrl: string | null; verified: boolean; }
export interface GatewayCall { method: string; url: string; headers: Record<string, string>; body: string | null; status: number; response: string | null;
  durationMs: number; error: string | null; }
export interface GatewayTestResult { ok: boolean; status: string; redirectUrl: string | null; providerReference: string | null; instructions: string | null;
  error: string | null; reference: string; calls: GatewayCall[]; }
