# ShareCall — নিরাপদ কলিং, চ্যাট ও স্ক্রিন শেয়ারিং অ্যাপ

ShareCall একটি সম্মতিভিত্তিক (consent-based) Android কলিং, ফোন নাম্বার/Gmail চ্যাট এবং ৬-ডিজিট কোড-যাচাইকৃত স্ক্রিন শেয়ারিং ও রিমোট গাইডেন্স অ্যাপ।

## গুরুত্বপূর্ণ শর্ত
- **ইন্টারনেট বা Wi-Fi আবশ্যক**: রিয়েল-টাইম কল, চ্যাট এবং লাইভ স্ক্রিন শেয়ারিংয়ের জন্য চালু ইন্টারনেট বা Wi-Fi সংযোগ থাকা বাধ্যতামূলক। ইন্টারনেট ছাড়া অ্যাপে প্রবেশ করা যাবে না।

## মূল ফিচারসমূহ
- **Google (Gmail) সাইন-ইন**: Jetpack Credential Manager দিয়ে নিরাপদ লগইন (আসল Gmail পাসওয়ার্ড কখনোই চাওয়া বা সংরক্ষণ করা হয় না)।
- **নাম্বার ও Gmail দিয়ে রিয়েল-টাইম চ্যাট**: কল বা স্ক্রিন শেয়ারের আগে সরাসরি চ্যাট ও ফোন ডায়ালার।
- **Bluetooth ও Gmail পেয়ারিং**: এককালীন সেশন PIN ও ৬-ডিজিট অনুমোদন কোড ছাড়া স্ক্রিন শেয়ার চালু হয় না।
- **লাইভ স্ক্রিন শেয়ার ও রিমোট গাইডেন্স**: Android `MediaProjection` দিয়ে লাইভ স্ক্রিন শেয়ার এবং নোটিফিকেশনে এক-ট্যাপে **বন্ধ করুন** বাটন।

## প্রজেক্ট স্ট্রাকচার
```text
.
├── .github/workflows/build-apk.yml   # GitHub Actions APK বিল্ড অটোমেশন
├── app/src/main/java/com/example/
│   ├── MainActivity.kt               # Edge-to-edge UI, Auth gate ও Navigation
│   ├── auth/GoogleAuthHelper.kt      # Credential Manager Google Sign-In
│   ├── data/
│   │   ├── Models.kt                 # Firestore ও UI ডেটা মডেল
│   │   └── ShareCallRepository.kt    # Firestore চ্যাট ও সেশন রিপোজিটরি
│   ├── service/ScreenShareService.kt # Foreground MediaProjection সার্ভিস
│   ├── ui/screens/                   # Auth, Home, Chat, Host, Helper, Profile
│   ├── ui/theme/                     # Deep Ocean Teal + Hind Siliguri থিম
│   ├── ui/viewmodel/                 # ShareCallViewModel
│   └── util/                         # CryptoHelper (SHA-256) ও Error Handler
├── firestore.rules                   # Zero-trust Firestore সিকিউরিটি রুলস
├── firestore.test.js                 # সিকিউরিটি রুলস টেস্ট স্যুট
└── firebase-blueprint.json           # ডেটাবেস স্কিমা ব্লুপ্রিন্ট
```

## GitHub থেকে APK বিল্ড করার নিয়ম
1. নিচের **GitHub** অপশন ব্যবহার করে প্রজেক্টটি আপনার GitHub রিপোজিটরিতে পুশ করুন।
2. GitHub রিপোজিটরিতে গিয়ে **Actions** ট্যাবে ক্লিক করুন।
3. **Build ShareCall APK** ওয়ার্কফ্লোটি স্বয়ংক্রিয়ভাবে চালু হবে (অথবা **Run workflow** চাপুন)।
4. বিল্ড শেষ হলে **Artifacts** অংশ থেকে **`ShareCall-Debug-APK`** ডাউনলোড করে আনজিপ করুন — ভেতরেই `app-debug.apk` পাবেন।

> **Google সাইন-ইন ও রিয়েল-টাইম চ্যাট চালু রাখতে:** রিপোজিটরির **Settings → Secrets and variables → Actions**-এ `GOOGLE_SERVICES_JSON` নামে AI Studio-র `app/google-services.json` ফাইলের পুরো কনটেন্ট যোগ করলে GitHub বিল্ডেও আসল Google সাইন-ইন ও চ্যাট পুরোপুরি কাজ করবে। (না দিলেও APK এরর ছাড়াই বিল্ড হবে।)
>
> **ঐচ্ছিক Release APK:** একইভাবে `KEYSTORE_BASE64`, `STORE_PASSWORD`, ও `KEY_PASSWORD` যোগ করলে ওয়ার্কফ্লো সাইনড Release APK-ও তৈরি করবে।
