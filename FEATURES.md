# iTeam — feature map (iPhone + Android)

Generated from the code on 29 Nov 2026. Use it as the checklist for big changes (e.g. languages): every screen below must be covered on both platforms.

## Modules (Module Store)

- **businessTasks** — Turn any message into work that gets done.
- **businessPro** — Repeat work automatically and see how the team is doing.
- **iLifeCare** — Look after family health together.
- **doctorPatient** — Prescriptions that land straight in your Care reminders.
- **admissions** — Every enquiry to admission: stages, tests, documents, fees and follow-ups.
- **vendors** — Suppliers, AMC contracts, rate cards, work orders, challans and bills — renewals never missed.
- **procurement** — Requisition → quotations → approval → purchase order → delivery → bill.
- **home** — Bills, appliances, warranties, repairs, society maintenance and papers for your home.
- **research** — Research projects: sources, findings, open questions and milestones — alone or with your team.
- **lostfound** — Post lost or found phones, documents, pets and belongings to your groups.
- **grievance** — Raise a private grievance from any group; the admin resolves it, or the owner if it's about an admin.
- **petCare** — Vaccinations, deworming, feeding, medicines, vet visits and grooming — synced to iLife Care.
- **travel** — Plan trips together — days, bookings, packing and expenses.
- **events** — Invite a chat or group — Going, Maybe or Can't.
- **rooms** — Public chat rooms with a room name — reveal only when you both agree.
- **safety** — One-press SOS with your location to the people you trust.
- **khata** — Udhaar khata for shops — who owes what, with UPI reminders.
- **tuition** — Students, attendance, fees and homework — parents see their child's.
- **rent** — Tenants, rent due, payments and repairs in one place.
- **legal** — Matters, hearing dates and client updates for advocates.
- **clinic** — Appointments, visit notes and bills for small clinics.
- **kids** — School, vaccinations, fees and timetable — shared with your partner.
- **bills** — Never miss a bill, EMI, insurance or PUC renewal.
- **attendance** — Punch in by phone, selfie + location, rotating QR or kiosk — with leaves, holidays and Tally export.
- **finance** — Income and expenses — personal or per company — with money from every module in one place.
- **financePro** — Cheques, bounce follow-ups, recurring payments, approvals, bank statements, savings and Tally.
- **survey** — Land, building, online and poll surveys — with photos, videos and GPS, online or offline.
- **crm** — Leads, follow-ups and quotes for every company you work in — managed together in team groups.
- **society** — Maintenance bills, complaints, notices and a gate & reception kiosk with visitor approvals and staff attendance.
- **stock** — Items with QR stickers, stock in and out, low-stock alerts and transfers between shops, warehouses and sites.
- **build** — Run a construction or real-estate company: projects, buildings, units, sales, partners, stock with QR stickers, machines, tests, approvals and an easy FSI calculator.
- **gymTraining** — Memberships, trainer sessions and payments — shared with your trainer, clients or family.
- **mindfulness** — Guided meditation, breathing and sleep — in English or Hindi.
- **teamWorkspace** — Keep office, trust and family separate.
- **filesKnowledge** — Every document your group shares, in one library.
- **aiAssistant** — Catch up in seconds — privately, on your iPhone.

## iPhone / iPad screens (SwiftUI views by area)

- **AI** (14): AISuggest, HolidayWarning, MyHolidaysView, CommissionCalculatorView, PhotoQualityView, HelpfulLinks, AIScanButton, AIScanSection, AIScanSheet, AISettingsView, AIButton, AIResultView, MyDayView, AutopilotSettingsView
- **Activity** (5): ActivityView, SyncStatusCard, MomentsView, MyProgressView, ProgressCard
- **Admin** (8): AdminPanelView, BanUserView, BannedView, AddAccessView, ComplaintsView, RaiseComplaintView, ComplaintDetail, GrievanceOfficerEditor
- **Albums** (1): AlbumView
- **Approvals** (4): ApprovalCard, DecisionSheet, ApprovalRequestView, ApprovalsListView
- **Attendance** (32): AttPunchModifier, AttKioskView, AttQRView, AttMembersView, AttLeavesView, AttLeaveDetail, AttLeaveEditor, AttHolidaysView, AttChangesView, AttReportsView, AttSettingsView, AttArchiveView, AttPunctualitySection, AttendanceHomeView, AttWelcomeView, AttStaffDashboard, AttTile, AttAction, AttLine, AttStatusChip, AttMemberRow, AttMonthGrid, AttSummaryTiles, AttMemberDetail, AttDayRow, AttMonthPicker, AttProfileHeader, AttMyView, AttMemberEditor, AttEntryEditor, AttMarkSheet, AttVisitRequest
- **Biz** (11): BizHomeView, BizParentRow, BizRow, BizParentView, BizLinkContact, BizLinkChat, BizArchiveView, BizEditor, BizRecordViewer, BizFilesList, BizAISection
- **Build** (26): BuildFSIView, BuildRow, BuildStatusPill, BuildFieldRow, BuildDateRow, BuildEditor, BuildListView, BuildDetail, BuildPlanSheet, BuildUnitsGrid, BuildGenerateUnits, BuildQRCard, BuildLabelsView, BuildScanView, BuildVaultView, BuildHomeView, BuildDashboard, BuildSalesView, BuildAvailableView, BuildClientView, BuildProjectEditor, BuildEnquirySheet, BuildBillSheet, StockHomeView, StoreEditor, StockTransferView
- **CRM** (6): CRMHomeView, CRMLeadRow, CRMLeadDetailView, CRMLeadEditor, CRMActivityEditor, CRMGroupEditor
- **Care** (9): CareHomeView, DoseRow, CareProfileView, CareProfileEditor, MedicineEditor, HealthEventEditor, VaultAddView, CarePaywall, CareOKSection
- **Chats** (25): AttachmentView, VoiceNoteView, PhotoStackView, StackCard, PhotoGridSheet, ChatListView, ConversationRow, RequestRow, PendingSyncView, AppUpdateBanner, ChatMediaView, ChatView, ChatWallpaper, GroupCallSheet, ChatRequestBanner, ChatTasksStrip, RecommendContactView, GroupPrivacyNotice, MessageBubble, ViewOnceBubble, ViewOnceViewer, NewChatView, ContactRow, NewGroupView, BroadcastView
- **CheckIn** (4): CheckInSheet, CheckInBanner, SafetyView, SafetyChatPicker
- **Contacts** (1): AddContactView
- **Docs** (3): DocumentsSection, DocumentLibraryView, DocumentEditor
- **Doctor** (8): DoctorHomeView, RxRow, RxStatusBadge, PickPatientView, PrescriptionEditor, RxTimesEditor, PrescriptionView, CarePrescriptionsSection
- **Events** (5): EventsHomeView, EventRow, EventPickChat, EventEditor, EventDetailView
- **Finance** (7): FinanceHomeView, FinEntryEditor, FinApproveView, FinBankImportView, FinGoalsView, FinProList, FinInsights
- **Fitness** (55): ActiveWorkoutView, PlaylistPicker, RestTimerCard, ExerciseGuideInline, ExerciseInfoView, ExerciseGuideButton, MetricTile, FitSectionTitle, TransformationCard, FitDayCard, FitRangeCard, FitReportsView, DayPlannerView, NightReviewView, FitDailyBar, ItemThumbnail, SavedPhotoButton, AITipCard, FitnessHomeView, HealthStrip, FirstAppear, FitnessView, WorkoutRow, PlanCard, QuickStartSheet, InBodyImportView, InBodyListView, InBodyDetailView, NutritionView, AddFoodSheet, CustomFoodSheet, EditFoodSheet, PlanEditorView, NutritionSummaryBlock, NutritionDayShareCard, FoodEntryShareCard, WorkoutShareCard, TrendShareCard, ShareBox, ShareStat, ShareChart, SendCardToChatSheet, SupplementsCard, SupplementListView, SupplementEditor, TransformationView, CaptureProgressSheet, ProgressDetailView, CompareView, SideBySide, DailyReminderToggle, ExercisePickerView, NewExerciseSheet, WorkoutEditorView, WorkoutDetailView
- **Games** (3): WinnerBlast, XOGamesView, XOBoardView
- **Groups** (7): TransferDutiesView, RaiseGrievanceView, GroupInfoView, AddMembersView, ContactInfoView, ChatWallpaperPicker, ChatPrivacyRows
- **Gym** (14): GymTransformationView, GymPhotoImage, GymPhotoCapture, GymCompareView, GymPhotoDetail, GymModuleView, MyGymView, GymHomeView, GymStat, GymMemberView, GymMemberEditor, GymPlanEditor, GymSessionEditor, GymPaymentEditor
- **Meetings** (7): MeetingsHomeView, MeetingRow, MeetingPickChat, MeetingEditor, MeetingDetailView, TaskMeetingsRow, PersonMeetingsSection
- **Mind** (14): MindHomeView, MindDaysChart, MindSection, SessionTile, SessionRow, SessionSetupSheet, MoodPicker, MeditationPlayerView, PlayerControlsSheet, AIMeditationSheet, MindHistoryView, ManualMeditationSheet, MindSettingsView, NaturalVoiceSettings
- **Modules** (8): ModuleRequestView, OwnerRequestsView, OwnerVerifyView, ModuleStoreView, ModuleIcon, ModuleBadge, ModuleDetailView, ModulePreviewScreen
- **Nearby** (2): NearbyView, NearbySetupView
- **Onboarding** (2): OnboardingView, WelcomeTour
- **People** (3): PeopleView, PersonEditor, PersonPickerMenu
- **Polls** (3): PollCard, PollVotesView, PollComposer
- **Rooms** (10): RoomsHomeView, RoomRow, ThreadRow, PersonaAvatar, RoomRulesView, CreateRoomView, PersonaSetupView, PersonaFields, RoomChatView, RoomDMView
- **Settings** (22): AppearanceView, ArchiveView, BackupView, RestoreOfferView, BubbleColorView, BusinessCardView, FAQView, NotificationSettingsView, NudgeCard, PermissionsView, PlusBadge, PlusView, PrivacyView, LockedChatsView, SettingsView, EditProfileView, ContactsListView, BlockedView, HowNotificationsWorkView, AboutView, AndroidBridgeView, StorageManageView
- **Shared** (5): AttachmentAdder, PendingAttachmentsRow, AttachmentThumb, LinkPreviewCard, RelationPicker
- **Society** (19): SocietyHomeView, SocCommitteeView, SocOwnerView, SocVisitorRow, SocBillRow, SocComplaintRow, SocNoticeRow, SocUnitsView, SocUnitEditor, SocBillsView, SocPaySheet, SocComplaintsView, SocComplaintDetail, SocComplaintEditor, SocVisitorsView, SocNoticesView, SocietyEditor, SocietyKioskView, SocGateVisitors
- **Survey** (5): SurveyHomeView, SurveyEditor, SurveyDetailView, SurveyResponseView, SurveyRespondView
- **Tasks** (15): FollowUpEditor, ProLockRow, TaskReportsView, TeamAwardsSection, TaskDashboardView, TaskRow, FlowChips, TaskDetailView, DueRow, TaskIdeasSection, TaskEditorView, TaskFilesSection, TaskExpensesSection, ExpenseEditor, TaskApprovalsSection
- **Views** (9): ViewsHomeView, MiniRow, PostCard, PostCommentsView, NewPostView, StatusViewer, AudiencesView, AudienceEditor, SendToChatSheet
- **Wallet** (4): WalletView, WalletCard, WalletDocView, WalletEditor

## Android screens (Compose functions by file)

- **AttFinUI.kt** (12): AttendanceHome, MonthStrip, NewCompanyDialog, LeaveDialog, AttCompanyScreen, AddMemberDialog, FinanceHome, FinRow, FinEditor, AttQRDialog, MemberDetail, VisitDialog
- **Builder.kt** (11): BuilderHome, ProjectEditor, BuildProjectScreen, RecRow, BuildRecScreen, UnitsGrid, GenerateUnits, BuildEditor, FieldInputs, ChoiceField, FSIScreen
- **Charts.kt** (1): ChartCard
- **ChatScreen.kt** (11): ChatScreen, SystemLine, Bubble, AttachmentView, TaskCard, GameDialog, PhotoSwiper, bubbleBrush, bubbleText, ChatWallpaper, WallpaperDialog
- **Chats.kt** (8): Avatar, ChatList, AddContactDialog, InviteDialog, ContactPicker, NewGroupScreen, GroupInfoScreen, BroadcastScreen
- **Dashboard.kt** (10): DashHeader, StatTile, StatRow, SectionTitle, AvatarStack, VioletCard, HorizontalCards, BarChartCard, LineChartCard, ChartCard
- **Extras.kt** (5): XScreen, BubbleColorScreen, HelpScreen, ModuleRequestScreen, PdfButton
- **Extras2UI.kt** (22): Scr, AddFab, Dlg, Fld, TaskExtras, ChatCard, ApprovalDialog, PollDialog, MeetingDialog, MeetingScreen, MeetingsScreen, ChatPicker, DoctorScreen, CareExtras, SurveyScreen, SurveyAnswerDialog, AlbumScreen, WalletScreen, MindScreen, MyDayScreen, ViewOnceBubble, ChatExtrasMenu
- **MainActivity.kt** (9): App, Home, StatusBar, Centered, Logo, SignInScreen, TopBack, WelcomeSetup, PermissionsList
- **Modules.kt** (11): ModuleTile, StatTiles, SectionHeader, ModulesHub, BizModuleScreen, Empty, BizRow, BizParentScreen, ClientAnswer, BizEditor, PersonPicker
- **Phase3bUI.kt** (13): Screen, Fab, Field, Form, Chips, CRMHome, LeadRow, LeadEditor, LeadScreen, SocietyHome, SocietyScreen, GymHome, GymMemberScreen
- **Phase4UI.kt** (11): P4Screen, ViewsScreen, PostComposer, EventsScreen, SafetyScreen, CareScreen, FightPractice, FightArena, HpBar, FightButton, HoldButton
- **Settings.kt** (12): SettingsTab, Row1, Back, MyDetailsScreen, PrivacyScreen, Toggle, AppearanceScreen, BottomBarScreen, ModuleStoreScreen, StoreRow, BackupScreen, BusinessCardDialog
- **Social.kt** (7): RoomsTab, RoomScreen, RoomDMScreen, NearbyScreen, NearbySetupDialog, MoreTab, ProfileScreen
- **Tasks.kt** (4): TasksTab, TaskScreen, TaskEditorDialog, FollowUpDialog

## Cross-platform features (must stay in step)

- Chats: direct, groups (owner/admins, key rotation), broadcast (200), @mentions, replies, reactions, edit/delete, view-once, disappearing, ✨ Magic moment, polls, approvals, meetings, recommend/share contact, clickable links, wallpaper
- Contacts: QR / invite link / scan / paste, Nearby, Rooms reveal, recommend, re-add after reinstall (key refresh)
- Presence: red online dot, last seen, now playing; activity strip above chats
- Tasks: personal/group, acceptance, policies, repeat (daily…yearly), extra reminders, add/remove people, dashboards
- Attendance: companies, members/admins, QR (live/daily/both), selfie in/out with retention, visits (approval), leave, holidays, resign / remove everywhere / archive, employee detail
- Finance, CRM, Stock/Builder, Legal, Clinic, Tuition, Rent, Khata, Society, Survey, Home (incl. Laundry), Research, Lost & Found, Procurement, Grievance, Gym (+InBody), Mind, Care
- Settings: appearance, permissions, backup (iCloud/Drive/OneDrive/file, compressed, selective), manage storage, business card, Moments, FAQ, invite, Made with iTeam toggle, owner panel (ban with reason)
- Android bridge: relay server relay.iteamchat.in (Google/Apple sign-in, push via FCM/APNs, encrypted envelopes)
