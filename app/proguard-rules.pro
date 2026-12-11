# These components are referenced by fully qualified name in private intents or service metadata.
-keepnames class com.pendock.ui.OnboardingActivity
-keepnames class com.pendock.ui.ProfileActivity
-keepnames class com.pendock.service.PenDockAccessibilityService
-keepnames class com.pendock.service.input.PenDetectionReceiver
-keepnames class com.pendock.service.mapper.MapperReceiver

# AndroidViewModelFactory constructs this ViewModel from its Application constructor.
-keepclassmembers class com.pendock.ui.profile.ProfilesViewModel {
    public <init>(android.app.Application);
}
