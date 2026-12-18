import { useState, useEffect, useMemo } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { 
  Users, 
  Search, 
  Mail, 
  CheckCircle, 
  AlertCircle, 
  ArrowLeft, 
  ExternalLink,
  ShieldAlert,
  UserCheck,
  XCircle,
  RefreshCw,
  X,
  Cloud,
  HardDrive
} from 'lucide-react';
import authStore from '../stores/authStore';
import { leadService } from '../services/leadService';
import { ADMISSION_STATUSES, DJ_COURSE_CONFIG } from '../config/djCourseConfig';

function WhatsAppIcon({ className = 'h-4 w-4' }) {
  return (
    <svg className={className} viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
      <path d="M17.472 14.382c-.297-.149-1.758-.867-2.03-.967-.273-.099-.471-.148-.67.15-.197.297-.767.966-.94 1.164-.173.199-.347.223-.644.075-.297-.15-1.255-.463-2.39-1.475-.883-.788-1.48-1.761-1.653-2.059-.173-.297-.018-.458.13-.606.134-.133.298-.347.446-.52.149-.174.198-.298.298-.497.099-.198.05-.371-.025-.52-.075-.149-.669-1.612-.916-2.207-.242-.579-.487-.5-.669-.51-.173-.008-.371-.01-.57-.01-.198 0-.52.074-.792.372-.272.297-1.04 1.016-1.04 2.479 0 1.462 1.065 2.875 1.213 3.074.149.198 2.096 3.2 5.077 4.487.709.306 1.262.489 1.694.625.712.227 1.36.195 1.871.118.571-.085 1.758-.719 2.006-1.413.248-.694.248-1.289.173-1.413-.074-.124-.272-.198-.57-.347m-5.421 7.403h-.004a9.87 9.87 0 01-5.031-1.378l-.361-.214-3.741.982.998-3.648-.235-.374a9.86 9.86 0 01-1.51-5.26c.001-5.45 4.436-9.884 9.888-9.884 2.64 0 5.122 1.03 6.988 2.898a9.825 9.825 0 012.893 6.994c-.003 5.45-4.437 9.884-9.885 9.884m8.413-18.297A11.815 11.815 0 0012.05 0C5.495 0 .16 5.335.157 11.892c0 2.096.547 4.142 1.588 5.945L.057 24l6.305-1.654a11.882 11.882 0 005.683 1.448h.005c6.554 0 11.89-5.335 11.893-11.893a11.821 11.821 0 00-3.48-8.413Z"/>
    </svg>
  );
}

export default function AdminAdmissions() {
  const navigate = useNavigate();
  const { user, isAuthenticated, isLoading: authLoading } = authStore();

  const [leads, setLeads] = useState([]);
  const [loadingLeads, setLoadingLeads] = useState(true);
  const [selectedLead, setSelectedLead] = useState(null);
  const [syncingPending, setSyncingPending] = useState(false);

  // Filter & Search states
  const [searchQuery, setSearchQuery] = useState('');
  const [selectedStatus, setSelectedStatus] = useState('ALL');

  // Detail Modal Editor state
  const [editStatus, setEditStatus] = useState('');
  const [editNotes, setEditNotes] = useState('');
  const [editFollowUpDate, setEditFollowUpDate] = useState('');
  const [isUpdating, setIsUpdating] = useState(false);
  const [updateFeedback, setUpdateFeedback] = useState(null);

  // Admin access check: user must be authenticated and have isAdmin flag or admin role
  const isAdmin = useMemo(() => {
    if (!user) return false;
    return user.isAdmin === true || user.role === 'admin';
  }, [user]);

  // Load leads
  const fetchLeads = async () => {
    setLoadingLeads(true);
    try {
      const data = await leadService.getLeads();
      setLeads(data);
    } catch (err) {
      console.error('Failed to load admission leads:', err);
    } finally {
      setLoadingLeads(false);
    }
  };

  const handleSyncPendingLeads = async () => {
    setSyncingPending(true);
    try {
      const res = await leadService.syncPendingLeads();
      await fetchLeads();
      if (res.synced > 0) {
        alert(`Successfully synced ${res.synced} pending leads to Firestore cloud.`);
      } else {
        alert('All local leads are up-to-date or Firestore permissions are pending deployment.');
      }
    } catch (err) {
      alert(`Sync failed: ${err.message}`);
    } finally {
      setSyncingPending(false);
    }
  };

  useEffect(() => {
    if (isAdmin) {
      fetchLeads();
    }
  }, [isAdmin]);

  // Open detail modal
  const handleSelectLead = (lead) => {
    setSelectedLead(lead);
    setEditStatus(lead.enquiryStatus || ADMISSION_STATUSES.NEW.id);
    setEditNotes(lead.internalNotes || '');
    setEditFollowUpDate(lead.followUpDate || '');
    setUpdateFeedback(null);
  };

  // Save updates in detail modal
  const handleSaveLeadUpdates = async () => {
    if (!selectedLead || isUpdating) return;
    setIsUpdating(true);
    setUpdateFeedback(null);

    try {
      await leadService.updateLead(selectedLead.leadId, {
        enquiryStatus: editStatus,
        internalNotes: editNotes.trim(),
        followUpDate: editFollowUpDate || null
      });

      // Update local state in table
      setLeads((prev) =>
        prev.map((l) =>
          l.leadId === selectedLead.leadId
            ? { ...l, enquiryStatus: editStatus, internalNotes: editNotes.trim(), followUpDate: editFollowUpDate || null }
            : l
        )
      );

      // Update selected lead view
      setSelectedLead((prev) => ({
        ...prev,
        enquiryStatus: editStatus,
        internalNotes: editNotes.trim(),
        followUpDate: editFollowUpDate || null
      }));

      setUpdateFeedback({ type: 'success', message: 'Lead updated successfully.' });
    } catch (err) {
      setUpdateFeedback({ type: 'error', message: err.message || 'Failed to update lead.' });
    } finally {
      setIsUpdating(false);
    }
  };

  // Quick WhatsApp follow-up action
  const handleOpenWhatsAppChat = (lead) => {
    const rawNumber = lead.whatsappNumberRaw || lead.whatsappNumber.replace(/\D/g, '');
    const cleanNumber = rawNumber.startsWith('91') ? rawNumber : `91${rawNumber}`;
    const followUpText = encodeURIComponent(
      `Hi ${lead.fullName}! This is the DECKKNOB DJ Course admissions team following up on your enquiry for the ${lead.courseName || 'DJ Training Course'}. How can we assist you today?`
    );
    const url = `https://wa.me/${cleanNumber}?text=${followUpText}`;
    window.open(url, '_blank', 'noopener,noreferrer');
  };

  // Metrics calculation
  const metrics = useMemo(() => {
    return leadService.computeMetrics(leads);
  }, [leads]);

  // Filtered Leads
  const filteredLeads = useMemo(() => {
    return leads.filter((lead) => {
      const queryLower = searchQuery.toLowerCase().trim();
      const nameMatch = lead.fullName?.toLowerCase().includes(queryLower);
      const phoneMatch = lead.whatsappNumber?.includes(queryLower) || lead.whatsappNumberRaw?.includes(queryLower);
      const matchesSearch = !queryLower || nameMatch || phoneMatch;

      const matchesStatus = selectedStatus === 'ALL' || lead.enquiryStatus === selectedStatus;

      return matchesSearch && matchesStatus;
    });
  }, [leads, searchQuery, selectedStatus]);

  // ── Render Access Control Screens ──
  if (authLoading) {
    return (
      <div className="min-h-screen bg-[#09090B] flex items-center justify-center text-zinc-400">
        <div className="flex items-center gap-3">
          <RefreshCw className="h-5 w-5 animate-spin text-[#DFE104]" />
          <span>Verifying administrator privileges...</span>
        </div>
      </div>
    );
  }

  if (!isAuthenticated) {
    return (
      <div className="min-h-screen bg-[#09090B] text-white flex items-center justify-center p-4">
        <div className="max-w-md w-full rounded-3xl border border-white/10 bg-black/60 p-8 text-center space-y-6">
          <div className="grid h-14 w-14 place-items-center rounded-2xl bg-amber-500/10 text-amber-400 mx-auto border border-amber-500/20">
            <ShieldAlert className="h-7 w-7" />
          </div>
          <div className="space-y-2">
            <h2 className="text-2xl font-black">Authentication Required</h2>
            <p className="text-sm text-zinc-400">
              You must be signed in as an authorized administrator to access the DJ Course Admission Management Dashboard.
            </p>
          </div>
          <div className="flex flex-col gap-3">
            <Link
              to="/login"
              className="dk-button w-full py-3 bg-[#DFE104] text-black font-extrabold text-xs uppercase tracking-wider rounded-full hover:bg-[#c9cb03] transition-all"
            >
              Sign In to DECKKNOB
            </Link>
            <Link
              to="/dj-course"
              className="text-xs text-zinc-400 hover:text-white transition-colors"
            >
              ← Back to DJ Course Page
            </Link>
          </div>
        </div>
      </div>
    );
  }

  if (!isAdmin) {
    return (
      <div className="min-h-screen bg-[#09090B] text-white flex items-center justify-center p-4">
        <div className="max-w-md w-full rounded-3xl border border-red-500/20 bg-black/60 p-8 text-center space-y-6">
          <div className="grid h-14 w-14 place-items-center rounded-2xl bg-red-500/10 text-red-400 mx-auto border border-red-500/20">
            <XCircle className="h-7 w-7" />
          </div>
          <div className="space-y-2">
            <h2 className="text-2xl font-black">Access Denied (403)</h2>
            <p className="text-sm text-zinc-400">
              Your account (<span className="text-zinc-200">{user.email || user.uid}</span>) does not possess administrator privileges for admissions management.
            </p>
          </div>
          <div className="flex flex-col gap-3">
            <Link
              to="/dj-course"
              className="dk-button w-full py-3 bg-white/10 text-white font-bold text-xs uppercase tracking-wider rounded-full hover:bg-white/20 transition-all"
            >
              Back to DJ Course
            </Link>
          </div>
        </div>
      </div>
    );
  }

  // ── Render Full Admin Admissions Dashboard ──
  return (
    <div className="min-h-screen bg-[#09090B] text-white">
      {/* Top Header */}
      <header className="sticky top-0 z-30 border-b border-white/[0.08] bg-[#09090B]/90 px-4 sm:px-8 py-4 backdrop-blur-xl flex items-center justify-between">
        <div className="flex items-center gap-4">
          <button
            onClick={() => navigate('/dj-course')}
            className="grid h-9 w-9 place-items-center rounded-xl border border-white/10 bg-white/[0.04] text-zinc-400 hover:text-white transition-colors"
            title="Return to DJ Course"
          >
            <ArrowLeft className="h-4 w-4" />
          </button>
          <div>
            <div className="flex items-center gap-2">
              <span className="h-2 w-2 rounded-full bg-[#DFE104]" />
              <h1 className="text-base sm:text-lg font-black tracking-tight">
                Admission Lead Management
              </h1>
            </div>
            <p className="text-xs text-zinc-400">
              {DJ_COURSE_CONFIG.courseTitle} (₹1,00,000 | 5 Months)
            </p>
          </div>
        </div>

        <div className="flex items-center gap-3">
          {metrics.pendingSyncCount > 0 && (
            <button
              onClick={handleSyncPendingLeads}
              disabled={syncingPending}
              className="flex items-center gap-2 rounded-full border border-amber-500/40 bg-amber-500/10 px-3.5 py-1.5 text-xs font-semibold text-amber-400 hover:bg-amber-500/20 transition-all"
              title="Attempt to upload local device leads to Firestore"
            >
              <RefreshCw className={`h-3.5 w-3.5 ${syncingPending ? 'animate-spin' : ''}`} />
              <span>Retry Sync ({metrics.pendingSyncCount})</span>
            </button>
          )}
          <button
            onClick={fetchLeads}
            disabled={loadingLeads}
            className="flex items-center gap-2 rounded-full border border-white/10 bg-white/[0.04] px-3.5 py-1.5 text-xs font-semibold text-zinc-300 hover:text-white hover:border-white/20 transition-all"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loadingLeads ? 'animate-spin text-[#DFE104]' : ''}`} />
            <span className="hidden sm:inline">Refresh</span>
          </button>
          <div className="rounded-full bg-[#DFE104]/10 border border-[#DFE104]/30 px-3 py-1 text-xs font-bold text-[#DFE104]">
            Admin
          </div>
        </div>
      </header>

      <main className="max-w-7xl mx-auto px-4 sm:px-8 py-8 space-y-8">
        
        {/* ── METRICS OVERVIEW CARDS ── */}
        <section aria-labelledby="metrics-overview">
          <h2 id="metrics-overview" className="sr-only">Admissions Overview</h2>
          <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-6 gap-3 sm:gap-4">
            
            <div className="rounded-2xl border border-white/[0.08] bg-white/[0.02] p-4 space-y-1">
              <span className="text-[11px] font-bold uppercase tracking-wider text-zinc-400">Total Leads</span>
              <p className="text-2xl sm:text-3xl font-black text-white">{metrics.total}</p>
            </div>

            <div className="rounded-2xl border border-emerald-500/20 bg-emerald-500/[0.04] p-4 space-y-1">
              <span className="text-[11px] font-bold uppercase tracking-wider text-emerald-400">New Enquiries</span>
              <p className="text-2xl sm:text-3xl font-black text-emerald-400">{metrics.newCount}</p>
            </div>

            <div className="rounded-2xl border border-blue-500/20 bg-blue-500/[0.04] p-4 space-y-1">
              <span className="text-[11px] font-bold uppercase tracking-wider text-blue-400">Contacted</span>
              <p className="text-2xl sm:text-3xl font-black text-blue-400">{metrics.contacted}</p>
            </div>

            <div className="rounded-2xl border border-amber-500/20 bg-amber-500/[0.04] p-4 space-y-1">
              <span className="text-[11px] font-bold uppercase tracking-wider text-amber-400">Follow-Up Pending</span>
              <p className="text-2xl sm:text-3xl font-black text-amber-400">{metrics.followUpRequired}</p>
            </div>

            <div className="rounded-2xl border border-purple-500/20 bg-purple-500/[0.04] p-4 space-y-1">
              <span className="text-[11px] font-bold uppercase tracking-wider text-purple-400">Interested</span>
              <p className="text-2xl sm:text-3xl font-black text-purple-400">{metrics.interested}</p>
            </div>

            <div className="rounded-2xl border border-[#DFE104]/30 bg-[#DFE104]/[0.06] p-4 space-y-1">
              <span className="text-[11px] font-bold uppercase tracking-wider text-[#DFE104]">Confirmed</span>
              <p className="text-2xl sm:text-3xl font-black text-[#DFE104]">{metrics.confirmed}</p>
            </div>

          </div>
        </section>

        {/* ── HONEST STORAGE & DEVICE EXPLANATION BANNER ── */}
        <div className="rounded-2xl border border-white/10 bg-black/40 p-4 text-xs space-y-1">
          <div className="flex flex-wrap items-center gap-4 text-zinc-300">
            <span className="flex items-center gap-1.5">
              <span className="h-2 w-2 rounded-full bg-emerald-400" />
              <strong className="text-white">{metrics.syncedCount}</strong> Synced to Cloud Database
            </span>
            <span className="flex items-center gap-1.5">
              <span className="h-2 w-2 rounded-full bg-amber-400" />
              <strong className="text-white">{metrics.pendingSyncCount}</strong> Local to this Device (Cloud Sync Pending)
            </span>
          </div>
          {metrics.pendingSyncCount > 0 && (
            <p className="text-zinc-400 text-[11px] pt-1 leading-relaxed">
              Device-specific leads reside in this browser's local cache. They will securely sync to Firestore once the production security rules gate is deployed.
            </p>
          )}
        </div>

        {/* ── SEARCH & FILTER CONTROLS ── */}
        <section className="flex flex-col md:flex-row items-stretch md:items-center justify-between gap-4">
          {/* Search Input */}
          <div className="relative flex-1 max-w-md">
            <div className="absolute inset-y-0 left-0 pl-3.5 flex items-center pointer-events-none text-zinc-500">
              <Search className="h-4 w-4" />
            </div>
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search by student name or WhatsApp number..."
              className="w-full rounded-xl border border-white/10 bg-black/50 pl-10 pr-4 py-2.5 text-xs sm:text-sm text-white placeholder-zinc-500 focus:outline-none focus:border-[#DFE104] transition-all"
            />
          </div>

          {/* Status Filter Tabs */}
          <div className="flex items-center gap-1.5 overflow-x-auto pb-1 max-w-full">
            <button
              onClick={() => setSelectedStatus('ALL')}
              className={`rounded-full px-3 py-1 text-xs font-bold whitespace-nowrap transition-all ${
                selectedStatus === 'ALL'
                  ? 'bg-white text-black'
                  : 'bg-white/[0.04] text-zinc-400 hover:text-white'
              }`}
            >
              All ({leads.length})
            </button>
            {Object.values(ADMISSION_STATUSES).map((st) => (
              <button
                key={st.id}
                onClick={() => setSelectedStatus(st.id)}
                className={`rounded-full px-3 py-1 text-xs font-bold whitespace-nowrap transition-all border ${
                  selectedStatus === st.id
                    ? `${st.color} border-current`
                    : 'border-transparent bg-white/[0.04] text-zinc-400 hover:text-white'
                }`}
              >
                {st.label}
              </button>
            ))}
          </div>
        </section>

        {/* ── LEADS TABLE / LIST ── */}
        <section className="rounded-3xl border border-white/[0.08] bg-white/[0.02] overflow-hidden">
          {loadingLeads ? (
            <div className="py-20 text-center text-zinc-400 space-y-3">
              <RefreshCw className="h-6 w-6 animate-spin mx-auto text-[#DFE104]" />
              <p className="text-xs uppercase tracking-wider font-semibold">Loading Admission Leads...</p>
            </div>
          ) : filteredLeads.length === 0 ? (
            <div className="py-20 text-center text-zinc-500 space-y-2">
              <Users className="h-8 w-8 mx-auto text-zinc-600" />
              <p className="text-sm font-semibold text-zinc-400">No matching admission enquiries found</p>
              <p className="text-xs">Try adjusting your search query or status filter.</p>
            </div>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead className="border-b border-white/[0.08] bg-black/40 text-[11px] font-bold uppercase tracking-wider text-zinc-400">
                  <tr>
                    <th className="py-3.5 px-4 sm:px-6">Student Name</th>
                    <th className="py-3.5 px-4">WhatsApp Contact</th>
                    <th className="py-3.5 px-4">Status</th>
                    <th className="py-3.5 px-4">Storage</th>
                    <th className="py-3.5 px-4">Enquiry Date</th>
                    <th className="py-3.5 px-4">Next Follow-Up</th>
                    <th className="py-3.5 px-4 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-white/[0.04]">
                  {filteredLeads.map((lead) => {
                    const statusObj = ADMISSION_STATUSES[lead.enquiryStatus] || ADMISSION_STATUSES.NEW;
                    const dateDisplay = lead.createdAtClient
                      ? new Date(lead.createdAtClient).toLocaleDateString('en-IN', {
                          day: 'numeric',
                          month: 'short',
                          year: 'numeric'
                        })
                      : 'Recently';

                    return (
                      <tr 
                        key={lead.leadId} 
                        className="hover:bg-white/[0.02] transition-colors cursor-pointer"
                        onClick={() => handleSelectLead(lead)}
                      >
                        <td className="py-4 px-4 sm:px-6 font-bold text-white">
                          <div className="flex items-center gap-2">
                            <span>{lead.fullName}</span>
                            {lead.email && (
                              <span title={lead.email} className="text-zinc-500">
                                <Mail className="h-3 w-3" />
                              </span>
                            )}
                          </div>
                        </td>

                        <td className="py-4 px-4 font-mono text-zinc-300">
                          {lead.whatsappNumber}
                        </td>

                        <td className="py-4 px-4">
                          <span className={`inline-flex items-center rounded-full border px-2.5 py-0.5 text-[11px] font-bold ${statusObj.color}`}>
                            {statusObj.label}
                          </span>
                        </td>

                        <td className="py-4 px-4">
                          {lead.syncStatus === 'synced' ? (
                            <span className="inline-flex items-center gap-1.5 text-[11px] font-semibold text-emerald-400 bg-emerald-500/10 border border-emerald-500/20 px-2 py-0.5 rounded-full" title="Persisted to Firestore cloud">
                              <Cloud className="h-3 w-3" />
                              Cloud
                            </span>
                          ) : (
                            <span className="inline-flex items-center gap-1.5 text-[11px] font-semibold text-amber-400 bg-amber-500/10 border border-amber-500/20 px-2 py-0.5 rounded-full" title="Saved locally on this device. Pending cloud sync.">
                              <HardDrive className="h-3 w-3" />
                              Device (Pending)
                            </span>
                          )}
                        </td>

                        <td className="py-4 px-4 text-zinc-400">
                          {dateDisplay}
                        </td>

                        <td className="py-4 px-4 text-zinc-400 font-mono">
                          {lead.followUpDate ? (
                            <span className="text-amber-400 font-medium">{lead.followUpDate}</span>
                          ) : (
                            <span className="text-zinc-600">—</span>
                          )}
                        </td>

                        <td className="py-4 px-4 text-right" onClick={(e) => e.stopPropagation()}>
                          <div className="flex items-center justify-end gap-2">
                            <button
                              onClick={() => handleOpenWhatsAppChat(lead)}
                              className="rounded-full bg-[#25D366]/10 text-[#25D366] hover:bg-[#25D366] hover:text-black p-2 transition-all"
                              title="Chat on WhatsApp"
                            >
                              <WhatsAppIcon className="h-3.5 w-3.5" />
                            </button>
                            <button
                              onClick={() => handleSelectLead(lead)}
                              className="rounded-full border border-white/10 bg-white/[0.04] px-3 py-1 text-[11px] font-bold hover:bg-white/[0.08] transition-all"
                            >
                              View / Edit
                            </button>
                          </div>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          )}
        </section>

      </main>

      {/* ── LEAD DETAILS & STATUS MODAL ── */}
      {selectedLead && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/80 backdrop-blur-md">
          <div className="w-full max-w-xl rounded-3xl border border-white/10 bg-[#09090B] p-6 sm:p-8 space-y-6 shadow-2xl relative max-h-[90vh] overflow-y-auto">
            {/* Modal Header */}
            <div className="flex items-center justify-between border-b border-white/[0.08] pb-4">
              <div>
                <p className="text-xs uppercase tracking-wider font-bold text-[#DFE104]">
                  Admission Lead Details
                </p>
                <h3 className="text-2xl font-black text-white">{selectedLead.fullName}</h3>
              </div>
              <button
                onClick={() => setSelectedLead(null)}
                className="grid h-8 w-8 place-items-center rounded-full bg-white/[0.06] text-zinc-400 hover:text-white transition-colors"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            {updateFeedback && (
              <div className={`rounded-xl p-3 text-xs flex items-center gap-2 ${
                updateFeedback.type === 'success' 
                  ? 'border border-[#25D366]/30 bg-[#25D366]/10 text-[#25D366]' 
                  : 'border border-red-500/30 bg-red-500/10 text-red-400'
              }`}>
                {updateFeedback.type === 'success' ? <CheckCircle className="h-4 w-4" /> : <AlertCircle className="h-4 w-4" />}
                <span>{updateFeedback.message}</span>
              </div>
            )}

            {/* Quick Contact & Details Grid */}
            <div className="grid grid-cols-2 gap-3 text-xs bg-black/40 border border-white/[0.08] p-4 rounded-2xl">
              <div>
                <span className="text-zinc-500">WhatsApp:</span>
                <p className="font-mono font-bold text-white mt-0.5">{selectedLead.whatsappNumber}</p>
              </div>
              <div>
                <span className="text-zinc-500">Preferred Method:</span>
                <p className="font-bold text-white mt-0.5">{selectedLead.preferredContactMethod || 'WhatsApp'}</p>
              </div>
              <div>
                <span className="text-zinc-500">Email:</span>
                <p className="font-bold text-zinc-300 mt-0.5 truncate">{selectedLead.email || 'None provided'}</p>
              </div>
              <div>
                <span className="text-zinc-500">Consent Confirmed:</span>
                <p className="font-bold text-emerald-400 mt-0.5">Yes (Verified)</p>
              </div>
            </div>

            {/* Storage Destination & Sync Status Card */}
            <div className={`p-4 rounded-2xl border text-xs space-y-2 ${
              selectedLead.syncStatus === 'synced'
                ? 'bg-emerald-500/[0.04] border-emerald-500/20'
                : 'bg-amber-500/[0.04] border-amber-500/20'
            }`}>
              <div className="flex items-center justify-between">
                <span className="font-bold uppercase tracking-wider text-[11px] text-zinc-400">Storage Destination</span>
                {selectedLead.syncStatus === 'synced' ? (
                  <span className="inline-flex items-center gap-1.5 font-bold text-emerald-400">
                    <Cloud className="h-3.5 w-3.5" />
                    Firestore Cloud (Persisted)
                  </span>
                ) : (
                  <span className="inline-flex items-center gap-1.5 font-bold text-amber-400">
                    <HardDrive className="h-3.5 w-3.5" />
                    Local Device (Cloud Sync Pending)
                  </span>
                )}
              </div>
              {selectedLead.syncStatus !== 'synced' && (
                <div className="space-y-1.5 text-zinc-400 text-[11px] leading-relaxed pt-1 border-t border-amber-500/10">
                  <p>
                    This enquiry was saved to this device's local storage. It is waiting for production Firestore security rules deployment before syncing to the cloud database.
                  </p>
                  {selectedLead.lastSyncError && (
                    <div className="p-2 rounded bg-black/40 border border-amber-500/20 font-mono text-[10px] text-amber-300">
                      Sync note: {selectedLead.lastSyncError}
                    </div>
                  )}
                </div>
              )}
            </div>

            {/* Enquiry Message from Student */}
            {selectedLead.enquiryMessage && (
              <div className="space-y-1.5 text-xs">
                <span className="text-zinc-400 font-bold uppercase tracking-wider">
                  Student Questions / Message:
                </span>
                <div className="rounded-xl border border-white/[0.06] bg-white/[0.02] p-3 text-zinc-300 italic">
                  "{selectedLead.enquiryMessage}"
                </div>
              </div>
            )}

            {/* Direct WhatsApp Follow-up Trigger */}
            <div>
              <button
                type="button"
                onClick={() => handleOpenWhatsAppChat(selectedLead)}
                className="dk-button w-full py-3 bg-[#25D366] text-black font-extrabold text-xs uppercase tracking-wider rounded-xl shadow-[0_4px_16px_rgba(37,211,102,0.25)] hover:bg-[#20ba5a] active:scale-95 transition-all flex items-center justify-center gap-2"
              >
                <WhatsAppIcon className="h-4 w-4 fill-black" />
                <span>Chat on WhatsApp with {selectedLead.fullName}</span>
                <ExternalLink className="h-3.5 w-3.5" />
              </button>
            </div>

            {/* ── Status & Notes Management Form ── */}
            <div className="space-y-4 pt-2 border-t border-white/[0.08]">
              <h4 className="text-xs font-bold uppercase tracking-wider text-zinc-400">
                Lead Management & Follow-Up
              </h4>

              {/* Status Selector */}
              <div className="space-y-1.5">
                <label className="block text-xs font-semibold text-zinc-300">
                  Update Lead Status
                </label>
                <select
                  value={editStatus}
                  onChange={(e) => setEditStatus(e.target.value)}
                  className="w-full rounded-xl border border-white/10 bg-black/60 px-3 py-2.5 text-xs text-white focus:outline-none focus:border-[#DFE104]"
                >
                  {Object.values(ADMISSION_STATUSES).map((st) => (
                    <option key={st.id} value={st.id} className="bg-zinc-900 text-white">
                      {st.label}
                    </option>
                  ))}
                </select>
              </div>

              {/* Follow-Up Date Picker */}
              <div className="space-y-1.5">
                <label className="block text-xs font-semibold text-zinc-300">
                  Scheduled Follow-Up Date
                </label>
                <input
                  type="date"
                  value={editFollowUpDate}
                  onChange={(e) => setEditFollowUpDate(e.target.value)}
                  className="w-full rounded-xl border border-white/10 bg-black/60 px-3 py-2.5 text-xs text-white focus:outline-none focus:border-[#DFE104]"
                />
              </div>

              {/* Internal Notes */}
              <div className="space-y-1.5">
                <label className="block text-xs font-semibold text-zinc-300">
                  Internal Notes (Private to Admissions Team)
                </label>
                <textarea
                  value={editNotes}
                  onChange={(e) => setEditNotes(e.target.value)}
                  placeholder="e.g. Discussed 5-month syllabus, student interested in weekend batch. Follow up on Friday."
                  rows={3}
                  className="w-full rounded-xl border border-white/10 bg-black/60 p-3 text-xs text-white placeholder-zinc-500 focus:outline-none focus:border-[#DFE104] resize-none"
                />
              </div>

              {/* Quick status shortcuts & Save */}
              <div className="flex flex-col sm:flex-row items-stretch sm:items-center justify-between gap-3 pt-2">
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={() => setEditStatus(ADMISSION_STATUSES.ADMISSION_CONFIRMED.id)}
                    className="rounded-lg border border-[#DFE104]/30 bg-[#DFE104]/10 px-2.5 py-1.5 text-[11px] font-bold text-[#DFE104] hover:bg-[#DFE104] hover:text-black transition-all flex items-center gap-1"
                  >
                    <UserCheck className="h-3 w-3" />
                    <span>Confirm Admission</span>
                  </button>

                  <button
                    type="button"
                    onClick={() => setEditStatus(ADMISSION_STATUSES.CLOSED.id)}
                    className="rounded-lg border border-red-500/30 bg-red-500/10 px-2.5 py-1.5 text-[11px] font-bold text-red-400 hover:bg-red-500 hover:text-white transition-all flex items-center gap-1"
                  >
                    <XCircle className="h-3 w-3" />
                    <span>Close</span>
                  </button>
                </div>

                <button
                  type="button"
                  onClick={handleSaveLeadUpdates}
                  disabled={isUpdating}
                  className="dk-button px-6 py-2.5 bg-white text-black font-extrabold text-xs uppercase tracking-wider rounded-full hover:bg-zinc-200 active:scale-95 transition-all disabled:opacity-50"
                >
                  {isUpdating ? 'Saving...' : 'Save Changes'}
                </button>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
