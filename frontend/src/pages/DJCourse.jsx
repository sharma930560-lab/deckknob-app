import { useEffect } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { ArrowLeft, Clock, IndianRupee, Disc3, ShieldCheck } from 'lucide-react';
import { DJ_COURSE_CONFIG, getWhatsAppEnquiryUrl } from '../config/djCourseConfig';
import AdmissionEnquiryForm from '../components/djCourse/AdmissionEnquiryForm';
import authStore from '../stores/authStore';

// Authentic WhatsApp SVG Icon for pristine visual fidelity
function WhatsAppIcon({ className = "w-5 h-5", ...props }) {
  return (
    <svg
      viewBox="0 0 24 24"
      width="24"
      height="24"
      fill="currentColor"
      className={className}
      aria-hidden="true"
      {...props}
    >
      <path d="M17.472 14.382c-.297-.149-1.758-.867-2.03-.967-.273-.099-.471-.148-.67.15-.197.297-.767.966-.94 1.164-.173.199-.347.223-.644.075-.297-.15-1.255-.463-2.39-1.475-.883-.788-1.48-1.761-1.653-2.059-.173-.297-.018-.458.13-.606.134-.133.298-.347.446-.52.149-.174.198-.298.298-.497.099-.198.05-.371-.025-.52-.075-.149-.669-1.612-.916-2.207-.242-.579-.487-.5-.669-.51-.173-.008-.371-.01-.57-.01-.198 0-.52.074-.792.372-.272.297-1.04 1.016-1.04 2.479 0 1.462 1.065 2.875 1.213 3.074.149.198 2.096 3.2 5.077 4.487.709.306 1.262.489 1.694.625.712.227 1.36.195 1.871.118.571-.085 1.758-.719 2.006-1.413.248-.694.248-1.289.173-1.413-.074-.124-.272-.198-.57-.347m-5.421 7.403h-.004a9.87 9.87 0 01-5.031-1.378l-.361-.214-3.741.982.998-3.648-.235-.374a9.86 9.86 0 01-1.51-5.26c.001-5.45 4.436-9.884 9.888-9.884 2.64 0 5.122 1.03 6.988 2.898a9.825 9.825 0 012.893 6.994c-.003 5.45-4.437 9.884-9.885 9.884m8.413-18.297A11.815 11.815 0 0012.05 0C5.495 0 .16 5.335.157 11.892c0 2.096.547 4.142 1.588 5.945L.057 24l6.305-1.654a11.882 11.882 0 005.683 1.448h.005c6.554 0 11.89-5.335 11.893-11.893a11.821 11.821 0 00-3.48-8.413z" />
    </svg>
  );
}

export default function DJCourse() {
  const navigate = useNavigate();
  const { user, isAuthenticated } = authStore();
  const isAdmin = user?.isAdmin === true || user?.role === 'admin';
  const enquiryUrl = getWhatsAppEnquiryUrl();

  useEffect(() => {
    // Dynamic document title & SEO meta description
    document.title = DJ_COURSE_CONFIG.seo.title;
    let metaDesc = document.querySelector('meta[name="description"]');
    if (!metaDesc) {
      metaDesc = document.createElement('meta');
      metaDesc.name = 'description';
      document.head.appendChild(metaDesc);
    }
    metaDesc.content = DJ_COURSE_CONFIG.seo.metaDescription;

    window.scrollTo({ top: 0, behavior: 'instant' });
  }, []);

  const handleBack = () => {
    if (window.history.length > 2) {
      navigate(-1);
    } else {
      navigate(isAuthenticated ? '/feed' : '/login');
    }
  };

  return (
    <div className="min-h-screen bg-[#09090B] text-[#FAFAFA] selection:bg-[#DFE104] selection:text-black">
      {/* ── Top Navigation Bar ── */}
      <header className="sticky top-0 z-50 border-b border-white/[0.08] bg-[#09090B]/90 backdrop-blur-xl">
        <div className="mx-auto flex h-16 max-w-6xl items-center justify-between px-4 sm:px-6">
          <div className="flex items-center gap-3">
            <button
              onClick={handleBack}
              className="dk-button h-10 w-10 rounded-full border border-white/10 bg-white/[0.04] text-zinc-300 hover:border-[#DFE104]/50 hover:bg-[#DFE104]/10 hover:text-[#DFE104] transition-all"
              aria-label="Go back to previous screen"
            >
              <ArrowLeft className="h-5 w-5" />
            </button>
            <Link
              to={isAuthenticated ? "/feed" : "/login"}
              className="flex items-center gap-2.5 focus:outline-none"
              aria-label="DECKKNOB Home"
            >
              <span className="grid h-9 w-9 place-items-center rounded-xl bg-[#DFE104] text-xs font-black text-black shadow-[0_0_16px_rgba(223,225,4,0.3)]">
                DK
              </span>
              <span className="text-xl font-black tracking-[-0.08em] text-[#FAFAFA]">
                DECKKNOB
              </span>
            </Link>
            <span className="hidden sm:inline-flex items-center gap-1.5 rounded-full border border-[#DFE104]/30 bg-[#DFE104]/10 px-3 py-1 text-[11px] font-bold uppercase tracking-wider text-[#DFE104]">
              <Disc3 className="h-3 w-3 animate-spin text-[#DFE104]" style={{ animationDuration: '4s' }} />
              DJ Course
            </span>
          </div>

          <div className="flex items-center gap-2.5 sm:gap-3">
            {isAdmin && (
              <Link
                to="/admin/admissions"
                className="dk-button h-10 px-3 sm:px-4 border border-[#DFE104]/40 bg-[#DFE104]/10 text-[#DFE104] font-bold text-xs uppercase tracking-wider rounded-full hover:bg-[#DFE104] hover:text-black transition-all flex items-center gap-1.5"
                title="Manage Admissions"
              >
                <span>Admin Dashboard</span>
              </Link>
            )}
            <a
              href={enquiryUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="dk-button h-10 px-4 sm:px-5 bg-[#25D366] text-black font-bold text-xs uppercase tracking-wider shadow-[0_0_20px_rgba(37,211,102,0.25)] hover:bg-[#20ba5a] active:scale-95 transition-all flex items-center gap-2"
              aria-label="Enquire on WhatsApp directly"
            >
              <WhatsAppIcon className="h-4 w-4 fill-black" />
              <span className="hidden xs:inline sm:inline">Enquire on WhatsApp</span>
              <span className="xs:hidden sm:hidden">WhatsApp</span>
            </a>
          </div>
        </div>
      </header>

      {/* ── Main Landing Content ── */}
      <main className="mx-auto max-w-6xl px-4 sm:px-6 py-10 sm:py-16 space-y-16 sm:space-y-24">
        
        {/* ── SECTION A: HERO SECTION ── */}
        <section aria-labelledby="hero-heading" className="relative text-center sm:text-left">
          {/* Background Vinyl Accent */}
          <div className="pointer-events-none absolute -top-12 -right-8 hidden lg:block opacity-10">
            <div className="h-96 w-96 rounded-full border-[24px] border-white/20 border-t-[#DFE104] animate-spin" style={{ animationDuration: '30s' }} />
          </div>

          <div className="max-w-3xl space-y-6">
            {/* Pill Tag */}
            <div className="inline-flex items-center gap-2 rounded-full border border-white/10 bg-white/[0.04] px-3.5 py-1.5 text-xs font-semibold text-zinc-300">
              <span className="h-2 w-2 rounded-full bg-[#DFE104] animate-pulse" />
              <span className="tracking-wide text-zinc-200 uppercase text-[11px] font-bold">
                {DJ_COURSE_CONFIG.courseTitle}
              </span>
            </div>

            {/* Primary Heading */}
            <h1
              id="hero-heading"
              className="text-4xl sm:text-6xl md:text-7xl font-black tracking-[-0.05em] text-[#FAFAFA] leading-[1.05]"
            >
              Learn DJing.<br />
              <span className="text-[#DFE104] drop-shadow-[0_0_35px_rgba(223,225,4,0.2)]">
                Build Your Sound.
              </span>
            </h1>

            {/* Supporting Text */}
            <p className="text-base sm:text-lg text-zinc-400 leading-relaxed font-normal max-w-2xl">
              {DJ_COURSE_CONFIG.supportingText}
            </p>

            {/* Prominent Package Display */}
            <div className="pt-2">
              <div className="inline-block rounded-2xl border border-[#DFE104]/30 bg-[#DFE104]/[0.06] p-4 sm:p-5 backdrop-blur-md">
                <p className="text-xs uppercase tracking-[0.2em] font-bold text-zinc-400 mb-1">
                  Comprehensive Training Package
                </p>
                <div className="flex flex-wrap items-baseline gap-2 sm:gap-3">
                  <span className="text-3xl sm:text-4xl md:text-5xl font-black tracking-tight text-[#DFE104]">
                    {DJ_COURSE_CONFIG.packagePriceDisplay}
                  </span>
                  <span className="text-xl sm:text-2xl font-light text-zinc-500">|</span>
                  <span className="text-xl sm:text-2xl font-bold tracking-tight text-white">
                    {DJ_COURSE_CONFIG.duration}
                  </span>
                </div>
              </div>
            </div>

            {/* Primary CTA Button */}
            <div className="pt-4 flex flex-col sm:flex-row items-stretch sm:items-center gap-4">
              <a
                href={enquiryUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="dk-button min-h-[52px] px-8 bg-[#25D366] text-black font-extrabold text-sm uppercase tracking-wider rounded-full shadow-[0_8px_30px_rgba(37,211,102,0.3)] hover:bg-[#20ba5a] hover:shadow-[0_8px_35px_rgba(37,211,102,0.4)] active:scale-95 transition-all flex items-center justify-center gap-3"
                aria-label="Enquire on WhatsApp about DJ Course"
              >
                <WhatsAppIcon className="h-5 w-5 fill-black" />
                <span>Enquire on WhatsApp</span>
              </a>

              <p className="text-xs text-zinc-500 text-center sm:text-left self-center">
                Direct WhatsApp response • No login required
              </p>
            </div>
          </div>
        </section>

        {/* ── SECTION B: COURSE PACKAGE SECTION ── */}
        <section aria-labelledby="package-section-heading" className="space-y-6">
          <div className="border-t border-white/[0.08] pt-12">
            <div className="flex items-center gap-2 mb-2">
              <span className="h-1.5 w-1.5 rounded-full bg-[#DFE104]" />
              <p className="text-xs font-bold uppercase tracking-[0.2em] text-[#DFE104]">
                Package Breakdown
              </p>
            </div>
            <h2
              id="package-section-heading"
              className="text-2xl sm:text-3xl font-black tracking-tight text-white"
            >
              Course Package
            </h2>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-3 gap-6">
            {/* Main Package Card */}
            <div className="md:col-span-2 rounded-[2rem] border border-white/[0.12] bg-gradient-to-b from-white/[0.06] to-white/[0.02] p-6 sm:p-10 backdrop-blur-xl relative overflow-hidden flex flex-col justify-between space-y-8">
              <div className="space-y-6">
                <div className="flex flex-wrap items-center justify-between gap-4">
                  <span className="inline-flex items-center gap-2 rounded-full bg-[#DFE104]/10 border border-[#DFE104]/30 px-3 py-1 text-xs font-bold text-[#DFE104] uppercase tracking-wider">
                    Official Training
                  </span>
                  <div className="flex items-center gap-2 text-zinc-400 text-xs font-medium">
                    <Clock className="h-4 w-4 text-[#DFE104]" />
                    <span>Duration: {DJ_COURSE_CONFIG.duration}</span>
                  </div>
                </div>

                <div className="space-y-2">
                  <h3 className="text-3xl sm:text-4xl font-black text-white tracking-tight">
                    {DJ_COURSE_CONFIG.courseTitle}
                  </h3>
                  <p className="text-sm sm:text-base text-zinc-400 leading-relaxed">
                    {DJ_COURSE_CONFIG.supportingText}
                  </p>
                </div>

                {/* Key Metrics Grid */}
                <div className="grid grid-cols-2 gap-4 pt-2">
                  <div className="rounded-2xl border border-white/[0.08] bg-black/40 p-4">
                    <div className="flex items-center gap-2 text-xs font-bold uppercase tracking-wider text-zinc-400 mb-1">
                      <Clock className="h-3.5 w-3.5 text-[#DFE104]" />
                      <span>Duration</span>
                    </div>
                    <p className="text-2xl sm:text-3xl font-black text-white">
                      {DJ_COURSE_CONFIG.duration}
                    </p>
                  </div>

                  <div className="rounded-2xl border border-white/[0.08] bg-black/40 p-4">
                    <div className="flex items-center gap-2 text-xs font-bold uppercase tracking-wider text-zinc-400 mb-1">
                      <IndianRupee className="h-3.5 w-3.5 text-[#DFE104]" />
                      <span>Package Fee</span>
                    </div>
                    <p className="text-2xl sm:text-3xl font-black text-[#DFE104]">
                      {DJ_COURSE_CONFIG.packagePriceDisplay}
                    </p>
                  </div>
                </div>
              </div>

              {/* Package Card WhatsApp CTA */}
              <div className="pt-4 border-t border-white/[0.08]">
                <a
                  href={enquiryUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="dk-button w-full sm:w-auto min-h-[48px] px-8 bg-[#25D366] text-black font-extrabold text-sm uppercase tracking-wider rounded-full shadow-[0_4px_24px_rgba(37,211,102,0.25)] hover:bg-[#20ba5a] active:scale-95 transition-all flex items-center justify-center gap-3"
                  aria-label="Enquire on WhatsApp about DJ Training Course"
                >
                  <WhatsAppIcon className="h-5 w-5 fill-black" />
                  <span>Enquire on WhatsApp</span>
                </a>
              </div>
            </div>

            {/* Quick Summary Card */}
            <div className="rounded-[2rem] border border-white/[0.08] bg-white/[0.03] p-6 sm:p-8 backdrop-blur-xl flex flex-col justify-between space-y-6">
              <div className="space-y-4">
                <div className="grid h-12 w-12 place-items-center rounded-2xl bg-[#DFE104]/10 border border-[#DFE104]/20 text-[#DFE104]">
                  <Disc3 className="h-6 w-6" />
                </div>
                <h4 className="text-xl font-bold text-white tracking-tight">
                  Package Overview
                </h4>
                <ul className="space-y-3 text-sm text-zinc-300">
                  <li className="flex items-center gap-2.5">
                    <ShieldCheck className="h-4 w-4 text-[#DFE104] shrink-0" />
                    <span>Course: {DJ_COURSE_CONFIG.courseTitle}</span>
                  </li>
                  <li className="flex items-center gap-2.5">
                    <ShieldCheck className="h-4 w-4 text-[#DFE104] shrink-0" />
                    <span>Duration: {DJ_COURSE_CONFIG.duration}</span>
                  </li>
                  <li className="flex items-center gap-2.5">
                    <ShieldCheck className="h-4 w-4 text-[#DFE104] shrink-0" />
                    <span>Package Price: {DJ_COURSE_CONFIG.packagePriceDisplay}</span>
                  </li>
                  <li className="flex items-center gap-2.5">
                    <ShieldCheck className="h-4 w-4 text-[#DFE104] shrink-0" />
                    <span>Enquiry Contact: {DJ_COURSE_CONFIG.contactPhoneDisplay}</span>
                  </li>
                </ul>
              </div>

              <div className="rounded-xl border border-white/10 bg-black/30 p-3.5 text-center">
                <p className="text-[11px] uppercase tracking-wider text-zinc-400 font-semibold">
                  Course Package
                </p>
                <p className="text-lg font-black text-white mt-0.5">
                  {DJ_COURSE_CONFIG.packageHighlight}
                </p>
              </div>
            </div>
          </div>
        </section>

        {/* ── SECTION C: COURSE ADMISSION ENQUIRY & WHATSAPP ── */}
        <section aria-labelledby="enquiry-heading" className="space-y-8">
          <div className="border-t border-white/[0.08] pt-12">
            <div className="flex items-center gap-2 mb-2">
              <span className="h-1.5 w-1.5 rounded-full bg-[#DFE104]" />
              <p className="text-xs font-bold uppercase tracking-[0.2em] text-[#DFE104]">
                Admissions & Enquiries
              </p>
            </div>
            <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-4">
              <div>
                <h2
                  id="enquiry-heading"
                  className="text-2xl sm:text-3xl md:text-4xl font-black text-white tracking-tight"
                >
                  {DJ_COURSE_CONFIG.enquiryHeading}
                </h2>
                <p className="text-sm sm:text-base text-zinc-400 mt-1 max-w-xl">
                  {DJ_COURSE_CONFIG.enquiryDescription}
                </p>
              </div>

              <a
                href={enquiryUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="inline-flex items-center gap-2 text-xs font-bold text-[#25D366] hover:underline shrink-0"
                aria-label="Direct WhatsApp enquiry without form"
              >
                <span>Or connect on WhatsApp directly</span>
                <span aria-hidden="true">→</span>
              </a>
            </div>
          </div>

          {/* Student Admission Enquiry Form Component */}
          <AdmissionEnquiryForm />
        </section>

        {/* ── SECTION D: CONTACT INFORMATION ── */}
        <section aria-labelledby="contact-heading" className="space-y-6">
          <div className="border-t border-white/[0.08] pt-12">
            <div className="flex items-center gap-2 mb-2">
              <span className="h-1.5 w-1.5 rounded-full bg-[#DFE104]" />
              <p className="text-xs font-bold uppercase tracking-[0.2em] text-[#DFE104]">
                Contact & Verification
              </p>
            </div>
            <h2
              id="contact-heading"
              className="text-2xl sm:text-3xl font-black tracking-tight text-white"
            >
              Contact Information
            </h2>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-4 sm:gap-6">
            {/* WhatsApp Contact Card */}
            <div className="rounded-2xl border border-white/[0.08] bg-white/[0.03] p-5 sm:p-6 backdrop-blur-md space-y-2">
              <p className="text-xs font-bold uppercase tracking-wider text-zinc-500">
                WhatsApp
              </p>
              <p className="text-lg sm:text-xl font-bold text-white tracking-tight">
                {DJ_COURSE_CONFIG.contactPhoneDisplay}
              </p>
              <a
                href={enquiryUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="inline-flex items-center gap-1.5 text-xs font-semibold text-[#25D366] hover:underline pt-1"
                aria-label="Open WhatsApp conversation"
              >
                <span>Open in WhatsApp</span>
                <span aria-hidden="true">→</span>
              </a>
            </div>

            {/* Course Package Card */}
            <div className="rounded-2xl border border-white/[0.08] bg-white/[0.03] p-5 sm:p-6 backdrop-blur-md space-y-2">
              <p className="text-xs font-bold uppercase tracking-wider text-zinc-500">
                Course Package
              </p>
              <p className="text-lg sm:text-xl font-bold text-[#DFE104] tracking-tight">
                {DJ_COURSE_CONFIG.packagePriceDisplay}
              </p>
              <p className="text-xs text-zinc-400 pt-1">
                One-time package fee
              </p>
            </div>

            {/* Duration Card */}
            <div className="rounded-2xl border border-white/[0.08] bg-white/[0.03] p-5 sm:p-6 backdrop-blur-md space-y-2">
              <p className="text-xs font-bold uppercase tracking-wider text-zinc-500">
                Duration
              </p>
              <p className="text-lg sm:text-xl font-bold text-white tracking-tight">
                {DJ_COURSE_CONFIG.duration}
              </p>
              <p className="text-xs text-zinc-400 pt-1">
                Structured training timeline
              </p>
            </div>
          </div>
        </section>

      </main>

      {/* ── Page Footer ── */}
      <footer className="border-t border-white/[0.08] bg-[#09090B] py-8 text-center text-xs text-zinc-500 pb-safe">
        <div className="mx-auto max-w-6xl px-4 flex flex-col sm:flex-row items-center justify-between gap-4">
          <div className="flex items-center gap-2">
            <span className="font-bold text-zinc-300">DECKKNOB</span>
            <span>•</span>
            <span>DJ & Underground Music Platform</span>
          </div>
          <div className="flex items-center gap-4">
            {isAdmin && (
              <Link
                to="/admin/admissions"
                className="text-[#DFE104] hover:underline font-semibold"
              >
                Admissions Admin
              </Link>
            )}
            <button
              onClick={handleBack}
              className="hover:text-[#DFE104] transition-colors"
            >
              Back to App
            </button>
            <a
              href={enquiryUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="text-[#25D366] hover:underline font-semibold"
            >
              WhatsApp Support
            </a>
          </div>
        </div>
      </footer>
    </div>
  );
}
