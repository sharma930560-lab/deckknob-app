import { useState } from 'react';
import { 
  User, 
  Phone, 
  Mail, 
  CheckCircle2, 
  Clock, 
  IndianRupee, 
  ShieldCheck, 
  AlertCircle,
  ExternalLink,
  RotateCcw
} from 'lucide-react';
import { 
  DJ_COURSE_CONFIG, 
  validateIndianMobile, 
  getPersonalizedWhatsAppEnquiryUrl 
} from '../../config/djCourseConfig';
import { leadService } from '../../services/leadService';

// WhatsApp brand SVG icon
function WhatsAppIcon({ className = 'h-5 w-5' }) {
  return (
    <svg className={className} viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
      <path d="M17.472 14.382c-.297-.149-1.758-.867-2.03-.967-.273-.099-.471-.148-.67.15-.197.297-.767.966-.94 1.164-.173.199-.347.223-.644.075-.297-.15-1.255-.463-2.39-1.475-.883-.788-1.48-1.761-1.653-2.059-.173-.297-.018-.458.13-.606.134-.133.298-.347.446-.52.149-.174.198-.298.298-.497.099-.198.05-.371-.025-.52-.075-.149-.669-1.612-.916-2.207-.242-.579-.487-.5-.669-.51-.173-.008-.371-.01-.57-.01-.198 0-.52.074-.792.372-.272.297-1.04 1.016-1.04 2.479 0 1.462 1.065 2.875 1.213 3.074.149.198 2.096 3.2 5.077 4.487.709.306 1.262.489 1.694.625.712.227 1.36.195 1.871.118.571-.085 1.758-.719 2.006-1.413.248-.694.248-1.289.173-1.413-.074-.124-.272-.198-.57-.347m-5.421 7.403h-.004a9.87 9.87 0 01-5.031-1.378l-.361-.214-3.741.982.998-3.648-.235-.374a9.86 9.86 0 01-1.51-5.26c.001-5.45 4.436-9.884 9.888-9.884 2.64 0 5.122 1.03 6.988 2.898a9.825 9.825 0 012.893 6.994c-.003 5.45-4.437 9.884-9.885 9.884m8.413-18.297A11.815 11.815 0 0012.05 0C5.495 0 .16 5.335.157 11.892c0 2.096.547 4.142 1.588 5.945L.057 24l6.305-1.654a11.882 11.882 0 005.683 1.448h.005c6.554 0 11.89-5.335 11.893-11.893a11.821 11.821 0 00-3.48-8.413Z"/>
    </svg>
  );
}

export default function AdmissionEnquiryForm() {
  // Form State
  const [fullName, setFullName] = useState('');
  const [whatsappNumber, setWhatsappNumber] = useState('');
  const [email, setEmail] = useState('');
  const [preferredContactMethod, setPreferredContactMethod] = useState('WhatsApp');
  const [enquiryMessage, setEnquiryMessage] = useState('');
  const [consentAccepted, setConsentAccepted] = useState(false);

  // Status & Validation State
  const [errors, setErrors] = useState({});
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [submittedLead, setSubmittedLead] = useState(null);
  const [generatedWhatsAppUrl, setGeneratedWhatsAppUrl] = useState('');

  // Real-time validation
  const validateForm = () => {
    const newErrors = {};

    if (!fullName.trim()) {
      newErrors.fullName = 'Full name is required.';
    } else if (fullName.trim().length < 2) {
      newErrors.fullName = 'Name must be at least 2 characters.';
    }

    const phoneValidation = validateIndianMobile(whatsappNumber);
    if (!phoneValidation.isValid) {
      newErrors.whatsappNumber = phoneValidation.error;
    }

    if (email.trim() && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.trim())) {
      newErrors.email = 'Please enter a valid email address.';
    }

    if (!consentAccepted) {
      newErrors.consentAccepted = 'Consent is required to submit your admission enquiry.';
    }

    setErrors(newErrors);
    return Object.keys(newErrors).length === 0;
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!validateForm() || isSubmitting) return;

    setIsSubmitting(true);
    setErrors({});

    try {
      // 1. Create lead record
      const lead = await leadService.createLead({
        fullName,
        whatsappNumber,
        email,
        preferredContactMethod,
        enquiryMessage,
        consentAccepted
      });

      // 2. Generate personalized WhatsApp enquiry URL
      const whatsappUrl = getPersonalizedWhatsAppEnquiryUrl({
        fullName: lead.fullName,
        whatsappNumber: lead.whatsappNumber
      });

      setSubmittedLead(lead);
      setGeneratedWhatsAppUrl(whatsappUrl);

      // Do NOT rely on delayed automatic window.open() after async operations
      // to prevent browser popup blockers from intercepting the user action.
      // Transitioning to the user-triggered CTA card provides 100% reliable click-through.
    } catch (err) {
      console.error('Admission enquiry submission error:', err);
      setErrors({ form: err.message || 'Unable to submit enquiry. Please try again.' });
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleReset = () => {
    setFullName('');
    setWhatsappNumber('');
    setEmail('');
    setPreferredContactMethod('WhatsApp');
    setEnquiryMessage('');
    setConsentAccepted(false);
    setErrors({});
    setSubmittedLead(null);
    setGeneratedWhatsAppUrl('');
  };

  return (
    <div className="rounded-[2.5rem] border border-white/10 bg-gradient-to-b from-white/[0.04] to-black/80 p-6 sm:p-10 md:p-12 backdrop-blur-xl shadow-2xl relative overflow-hidden">
      {/* Decorative ambient background accent */}
      <div 
        className="pointer-events-none absolute -right-20 -top-20 h-64 w-64 rounded-full bg-[#DFE104]/10 blur-3xl" 
        aria-hidden="true" 
      />

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-8 lg:gap-12 items-start relative z-10">
        
        {/* ── Left Column: Course Package Info & Value Summary ── */}
        <div className="lg:col-span-5 space-y-6">
          <div className="space-y-3">
            <div className="inline-flex items-center gap-2 rounded-full bg-[#DFE104]/10 border border-[#DFE104]/30 px-3 py-1 text-xs font-bold text-[#DFE104] uppercase tracking-wider">
              <span>Official Admissions</span>
            </div>
            <h3 className="text-2xl sm:text-3xl font-black text-white tracking-tight leading-tight">
              Apply for {DJ_COURSE_CONFIG.courseTitle}
            </h3>
            <p className="text-sm text-zinc-400 leading-relaxed">
              Submit your enquiry to connect directly with course admissions on WhatsApp. We share the syllabus, class schedule, and admission procedure.
            </p>
          </div>

          {/* Package Details Pill Card */}
          <div className="rounded-2xl border border-white/[0.08] bg-black/40 p-5 space-y-4">
            <p className="text-xs font-bold uppercase tracking-wider text-zinc-400">
              Package Summary
            </p>
            <div className="space-y-3">
              <div className="flex items-center justify-between text-sm">
                <span className="text-zinc-400 flex items-center gap-2">
                  <Clock className="h-4 w-4 text-[#DFE104]" />
                  Duration
                </span>
                <span className="font-bold text-white">{DJ_COURSE_CONFIG.duration}</span>
              </div>
              <div className="flex items-center justify-between text-sm">
                <span className="text-zinc-400 flex items-center gap-2">
                  <IndianRupee className="h-4 w-4 text-[#DFE104]" />
                  Package Price
                </span>
                <span className="font-black text-[#DFE104] text-lg">
                  {DJ_COURSE_CONFIG.packagePriceDisplay}
                </span>
              </div>
              <div className="flex items-center justify-between text-sm pt-2 border-t border-white/[0.06]">
                <span className="text-zinc-400 flex items-center gap-2">
                  <WhatsAppIcon className="h-4 w-4 fill-[#25D366]" />
                  Direct Enquiry
                </span>
                <span className="font-semibold text-white">{DJ_COURSE_CONFIG.contactPhoneDisplay}</span>
              </div>
            </div>
          </div>

          {/* Verification & Privacy Promise */}
          <div className="rounded-2xl border border-white/[0.06] bg-white/[0.02] p-4 text-xs text-zinc-400 space-y-2">
            <div className="flex items-center gap-2 font-bold text-zinc-300">
              <ShieldCheck className="h-4 w-4 text-[#DFE104]" />
              <span>Admissions Privacy Notice</span>
            </div>
            <p className="leading-relaxed">
              Your contact information is collected exclusively by DECKKNOB to communicate course curriculum, schedule, and admission details. It is never sold, shared, or used for spam.
            </p>
          </div>
        </div>

        {/* ── Right Column: Form or Success Confirmation ── */}
        <div className="lg:col-span-7">
          {submittedLead ? (
            /* ── SUCCESS STATE CARD ── */
            <div className="rounded-2xl border border-[#25D366]/30 bg-[#25D366]/[0.06] p-6 sm:p-8 space-y-6">
              <div className="flex items-start justify-between gap-3">
                <div className="flex items-center gap-3">
                  <div className="grid h-12 w-12 place-items-center rounded-2xl bg-[#25D366]/20 text-[#25D366]">
                    <CheckCircle2 className="h-7 w-7" />
                  </div>
                  <div>
                    <h4 className="text-xl font-black text-white">Enquiry Prepared!</h4>
                    <p className="text-xs text-zinc-300">Ready to chat with Course Admissions.</p>
                  </div>
                </div>

                {/* Honest Sync Status Badge */}
                <div>
                  {submittedLead.syncStatus === 'synced' ? (
                    <span className="inline-flex items-center gap-1 rounded-full border border-emerald-500/30 bg-emerald-500/10 px-2.5 py-0.5 text-[10px] font-bold text-emerald-400 uppercase tracking-wider">
                      <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" />
                      Saved to Cloud Database
                    </span>
                  ) : (
                    <span className="inline-flex items-center gap-1 rounded-full border border-amber-500/30 bg-amber-500/10 px-2.5 py-0.5 text-[10px] font-bold text-amber-400 uppercase tracking-wider">
                      <span className="h-1.5 w-1.5 rounded-full bg-amber-400" />
                      Saved on Device (Cloud Sync Pending)
                    </span>
                  )}
                </div>
              </div>

              {/* Honest Explanation Message */}
              <div className="rounded-xl border border-white/10 bg-black/40 p-4 text-xs text-zinc-300 space-y-2 leading-relaxed">
                {submittedLead.syncStatus === 'synced' ? (
                  <p>
                    Your enquiry details have been securely recorded in our admissions database. Tap the green button below to connect with the admissions team on WhatsApp.
                  </p>
                ) : (
                  <p>
                    Your enquiry details are verified and preserved on this device. Cloud database write is currently awaiting administrative rules activation. Please click below to send your enquiry directly to Admissions on WhatsApp.
                  </p>
                )}
              </div>

              {/* Summary Pill Grid */}
              <div className="rounded-xl border border-white/10 bg-black/40 p-4 text-sm space-y-2">
                <p className="text-xs font-bold uppercase tracking-wider text-zinc-400">
                  Enquiry Details
                </p>
                <div className="grid grid-cols-2 gap-2 text-xs">
                  <div>
                    <span className="text-zinc-500">Name:</span>
                    <p className="font-bold text-white truncate">{submittedLead.fullName}</p>
                  </div>
                  <div>
                    <span className="text-zinc-500">WhatsApp:</span>
                    <p className="font-bold text-white">{submittedLead.whatsappNumber}</p>
                  </div>
                  <div>
                    <span className="text-zinc-500">Course:</span>
                    <p className="font-bold text-white">{submittedLead.courseName}</p>
                  </div>
                  <div>
                    <span className="text-zinc-500">Package:</span>
                    <p className="font-bold text-[#DFE104]">{submittedLead.coursePrice}</p>
                  </div>
                </div>
              </div>

              {/* Clear notice that user manual dispatch is required */}
              <div className="space-y-3 pt-2">
                <a
                  href={generatedWhatsAppUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="dk-button w-full min-h-[52px] px-8 bg-[#25D366] text-black font-black text-sm uppercase tracking-wider rounded-full shadow-[0_6px_28px_rgba(37,211,102,0.35)] hover:bg-[#20ba5a] active:scale-95 transition-all flex items-center justify-center gap-3"
                  aria-label="Open WhatsApp and send enquiry to admissions"
                >
                  <WhatsAppIcon className="h-5 w-5 fill-black" />
                  <span>Open WhatsApp & Send Enquiry</span>
                  <ExternalLink className="h-4 w-4" />
                </a>

                <p className="text-[11px] text-zinc-400 text-center leading-normal">
                  Clicking opens WhatsApp with your pre-filled enquiry. Please review and tap <strong className="text-white">Send</strong> in WhatsApp to complete your message.
                </p>
              </div>

              <div className="pt-2 text-center">
                <button
                  type="button"
                  onClick={handleReset}
                  className="inline-flex items-center gap-2 text-xs text-zinc-400 hover:text-white transition-colors"
                >
                  <RotateCcw className="h-3 w-3" />
                  <span>Submit Another Enquiry</span>
                </button>
              </div>
            </div>
          ) : (
            /* ── ENQUIRY FORM ── */
            <form onSubmit={handleSubmit} className="space-y-5" noValidate>
              {errors.form && (
                <div className="rounded-xl border border-red-500/30 bg-red-500/10 p-3.5 text-xs text-red-400 flex items-center gap-2">
                  <AlertCircle className="h-4 w-4 shrink-0" />
                  <span>{errors.form}</span>
                </div>
              )}

              {/* Full Name */}
              <div className="space-y-1.5">
                <label htmlFor="student-full-name" className="block text-xs font-bold uppercase tracking-wider text-zinc-300">
                  Full Name <span className="text-[#DFE104]">*</span>
                </label>
                <div className="relative">
                  <div className="absolute inset-y-0 left-0 pl-3.5 flex items-center pointer-events-none text-zinc-500">
                    <User className="h-4 w-4" />
                  </div>
                  <input
                    id="student-full-name"
                    type="text"
                    value={fullName}
                    onChange={(e) => setFullName(e.target.value)}
                    placeholder="e.g. Aryan Sharma"
                    maxLength={100}
                    disabled={isSubmitting}
                    className={`w-full rounded-xl border bg-black/50 pl-10 pr-4 py-3 text-sm text-white placeholder-zinc-500 focus:outline-none transition-all ${
                      errors.fullName 
                        ? 'border-red-500 focus:border-red-400 focus:ring-1 focus:ring-red-400' 
                        : 'border-white/10 focus:border-[#DFE104] focus:ring-1 focus:ring-[#DFE104]'
                    }`}
                  />
                </div>
                {errors.fullName && (
                  <p className="text-[11px] text-red-400 font-medium pl-1">{errors.fullName}</p>
                )}
              </div>

              {/* WhatsApp Number (Indian Mobile) */}
              <div className="space-y-1.5">
                <label htmlFor="student-whatsapp-number" className="block text-xs font-bold uppercase tracking-wider text-zinc-300">
                  WhatsApp Number (India) <span className="text-[#DFE104]">*</span>
                </label>
                <div className="relative">
                  <div className="absolute inset-y-0 left-0 pl-3.5 flex items-center pointer-events-none text-zinc-500">
                    <Phone className="h-4 w-4" />
                  </div>
                  <input
                    id="student-whatsapp-number"
                    type="tel"
                    value={whatsappNumber}
                    onChange={(e) => setWhatsappNumber(e.target.value)}
                    placeholder="e.g. 9876543210 or +91 98765 43210"
                    maxLength={20}
                    disabled={isSubmitting}
                    className={`w-full rounded-xl border bg-black/50 pl-10 pr-4 py-3 text-sm text-white placeholder-zinc-500 focus:outline-none transition-all ${
                      errors.whatsappNumber 
                        ? 'border-red-500 focus:border-red-400 focus:ring-1 focus:ring-red-400' 
                        : 'border-white/10 focus:border-[#DFE104] focus:ring-1 focus:ring-[#DFE104]'
                    }`}
                  />
                </div>
                {errors.whatsappNumber ? (
                  <p className="text-[11px] text-red-400 font-medium pl-1">{errors.whatsappNumber}</p>
                ) : (
                  <p className="text-[11px] text-zinc-500 pl-1">Enter your 10-digit mobile number connected to WhatsApp.</p>
                )}
              </div>

              {/* Email Address (Optional) */}
              <div className="space-y-1.5">
                <div className="flex items-center justify-between">
                  <label htmlFor="student-email" className="block text-xs font-bold uppercase tracking-wider text-zinc-300">
                    Email Address
                  </label>
                  <span className="text-[11px] text-zinc-500 font-medium">Optional</span>
                </div>
                <div className="relative">
                  <div className="absolute inset-y-0 left-0 pl-3.5 flex items-center pointer-events-none text-zinc-500">
                    <Mail className="h-4 w-4" />
                  </div>
                  <input
                    id="student-email"
                    type="email"
                    value={email}
                    onChange={(e) => setEmail(e.target.value)}
                    placeholder="e.g. aryan@example.com"
                    maxLength={100}
                    disabled={isSubmitting}
                    className={`w-full rounded-xl border bg-black/50 pl-10 pr-4 py-3 text-sm text-white placeholder-zinc-500 focus:outline-none transition-all ${
                      errors.email 
                        ? 'border-red-500 focus:border-red-400 focus:ring-1 focus:ring-red-400' 
                        : 'border-white/10 focus:border-[#DFE104] focus:ring-1 focus:ring-[#DFE104]'
                    }`}
                  />
                </div>
                {errors.email && (
                  <p className="text-[11px] text-red-400 font-medium pl-1">{errors.email}</p>
                )}
              </div>

              {/* Preferred Contact Method */}
              <div className="space-y-1.5">
                <label className="block text-xs font-bold uppercase tracking-wider text-zinc-300">
                  Preferred Contact Method
                </label>
                <div className="grid grid-cols-2 gap-3">
                  <button
                    type="button"
                    onClick={() => setPreferredContactMethod('WhatsApp')}
                    className={`rounded-xl border p-3 text-xs font-bold uppercase tracking-wider transition-all flex items-center justify-center gap-2 ${
                      preferredContactMethod === 'WhatsApp'
                        ? 'border-[#25D366] bg-[#25D366]/10 text-[#25D366]'
                        : 'border-white/10 bg-black/40 text-zinc-400 hover:text-white'
                    }`}
                  >
                    <WhatsAppIcon className="h-4 w-4 fill-current" />
                    <span>WhatsApp</span>
                  </button>

                  <button
                    type="button"
                    onClick={() => setPreferredContactMethod('Phone')}
                    className={`rounded-xl border p-3 text-xs font-bold uppercase tracking-wider transition-all flex items-center justify-center gap-2 ${
                      preferredContactMethod === 'Phone'
                        ? 'border-[#DFE104] bg-[#DFE104]/10 text-[#DFE104]'
                        : 'border-white/10 bg-black/40 text-zinc-400 hover:text-white'
                    }`}
                  >
                    <Phone className="h-4 w-4" />
                    <span>Phone Call</span>
                  </button>
                </div>
              </div>

              {/* Enquiry Message (Optional) */}
              <div className="space-y-1.5">
                <div className="flex items-center justify-between">
                  <label htmlFor="student-enquiry-message" className="block text-xs font-bold uppercase tracking-wider text-zinc-300">
                    Enquiry Message / Questions
                  </label>
                  <span className="text-[11px] text-zinc-500 font-medium">Optional</span>
                </div>
                <div className="relative">
                  <textarea
                    id="student-enquiry-message"
                    value={enquiryMessage}
                    onChange={(e) => setEnquiryMessage(e.target.value)}
                    placeholder="Tell us about your background or any specific questions about timings or curriculum..."
                    rows={3}
                    maxLength={500}
                    disabled={isSubmitting}
                    className="w-full rounded-xl border border-white/10 bg-black/50 p-3 text-sm text-white placeholder-zinc-500 focus:outline-none focus:border-[#DFE104] focus:ring-1 focus:ring-[#DFE104] transition-all resize-none"
                  />
                </div>
                <div className="text-right text-[11px] text-zinc-500">
                  {enquiryMessage.length}/500
                </div>
              </div>

              {/* Explicit Consent Checkbox */}
              <div className="space-y-1 pt-1">
                <label className="flex items-start gap-3 cursor-pointer group">
                  <input
                    type="checkbox"
                    checked={consentAccepted}
                    onChange={(e) => setConsentAccepted(e.target.checked)}
                    disabled={isSubmitting}
                    className="mt-1 h-4 w-4 rounded border-white/20 bg-black/50 text-[#DFE104] focus:ring-[#DFE104] focus:ring-offset-0 cursor-pointer accent-[#DFE104]"
                  />
                  <span className="text-xs text-zinc-300 leading-normal select-none">
                    I consent to being contacted by the DECKKNOB course admissions team via WhatsApp or phone regarding my DJ course enquiry.
                  </span>
                </label>
                {errors.consentAccepted && (
                  <p className="text-[11px] text-red-400 font-medium pl-7">{errors.consentAccepted}</p>
                )}
              </div>

              {/* Submit CTA */}
              <div className="pt-2">
                <button
                  type="submit"
                  disabled={isSubmitting}
                  className="dk-button w-full min-h-[50px] px-8 bg-[#25D366] text-black font-extrabold text-sm uppercase tracking-wider rounded-full shadow-[0_6px_24px_rgba(37,211,102,0.25)] hover:bg-[#20ba5a] active:scale-95 disabled:opacity-50 disabled:cursor-not-allowed transition-all flex items-center justify-center gap-3"
                >
                  <WhatsAppIcon className="h-5 w-5 fill-black" />
                  <span>{isSubmitting ? 'Preparing Enquiry...' : 'Submit & Chat on WhatsApp'}</span>
                </button>
              </div>
            </form>
          )}
        </div>

      </div>
    </div>
  );
}
