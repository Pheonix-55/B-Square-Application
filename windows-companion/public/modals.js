// Desktop Modals for B Square Windows Companion (Zero innerHTML — pure safe DOM nodes)

import {
  addDaysIso,
  buildClientLedger,
  buildInvoiceMessage,
  buildUpiPaymentUri,
  CA_SERVICE_PRESETS,
  clearNode,
  currentFinancialYear,
  downloadCsv,
  el,
  ENTITY_TYPES,
  EXPENSE_CATEGORIES,
  financialYearOptions,
  formatDisplayDate,
  formatInr,
  getUserRoleMeta,
  INDIAN_STATES,
  invoiceBalancePaise,
  invoiceReimbursementPaise,
  isInvoiceOverdue,
  isValidUpiId,
  openWhatsAppWeb,
  paiseToEditable,
  parseRupeesToPaise,
  PAYMENT_MODES,
  REIMBURSEMENT_PRESETS,
  RETAINER_FREQUENCIES,
  todayIso,
  USER_ROLES,
} from './utils.js';
import {
  cancelInvoice,
  computeInvoiceTotals,
  deleteClient,
  deleteExpense,
  deleteInvoice,
  formatSerialInvoiceNumber,
  issueDraftInvoice,
  logReminderSent,
  recordPayment,
  resetInvoiceToUnpaid,
  reviewExpense,
  saveClient,
  saveExpense,
  saveInvoice,
  saveRetainer,
  saveTeamMember,
  undoPayment,
} from './firebase-sync.js';
import {
  dispatchSingleInvoiceEmail,
  logLocalReminderEvent,
} from './reminders-tab.js';
import {
  printClientLedgerDocument,
  printInvoiceDocument,
  printPaymentReceiptDocument,
} from './print-sheets.js';
import { createQrSvgElement } from './qr.js';

export function closeModal() {
  const root = document.getElementById('modal-root');
  if (root) clearNode(root);
}

function showModal(title, bodyNodes, footerNodes, maxWidth = '780px') {
  const root = document.getElementById('modal-root');
  if (!root) return;
  clearNode(root);

  const panel = el('div', { className: 'modal-panel', style: { maxWidth } },
    el('div', { className: 'modal-header' },
      el('h2', {}, title),
      el('button', { className: 'btn btn-sm', onClick: closeModal }, '✕ Close')
    ),
    el('div', { className: 'modal-body' }, ...(Array.isArray(bodyNodes) ? bodyNodes : [bodyNodes])),
    footerNodes?.length
      ? el('div', { className: 'modal-footer' }, ...footerNodes)
      : null
  );

  const backdrop = el('div', {
    className: 'modal-backdrop',
    onClick: (ev) => { if (ev.target === backdrop) closeModal(); },
  }, panel);

  root.appendChild(backdrop);
}

function fieldWrap(labelText, inputNode, full = false) {
  return el('div', { className: full ? 'field field-full' : 'field' },
    el('label', {}, labelText),
    inputNode
  );
}

export function openClientModal(ctx, existing = null) {
  const nameIn = el('input', { className: 'field-input', value: existing?.name || '', placeholder: 'e.g. Apex Precision Pvt Ltd' });
  const entitySel = el('select', { className: 'select-input' },
    ...ENTITY_TYPES.map((t) => el('option', { value: t.value, selected: (existing?.entityType || 'PRIVATE_LIMITED') === t.value }, t.label))
  );
  const contactIn = el('input', { className: 'field-input', value: existing?.contactPerson || '', placeholder: 'Director / Proprietor Name' });
  const phoneIn = el('input', { className: 'field-input', value: existing?.phone || '', placeholder: '+91 98XXXXXXXX' });
  const emailIn = el('input', { className: 'field-input', value: existing?.email || '', placeholder: 'accounts@client.com' });
  const gstinIn = el('input', { className: 'field-input mono', value: existing?.gstin || '', placeholder: '15-char GSTIN (optional)' });
  const panIn = el('input', { className: 'field-input mono', value: existing?.pan || '', placeholder: '10-char PAN (optional)' });
  const stateSel = el('select', { className: 'select-input' },
    ...INDIAN_STATES.map((s) => el('option', { value: s.code, selected: (existing?.stateCode || '33') === s.code }, `${s.name} (${s.code})`))
  );
  const addressIn = el('textarea', { className: 'field-textarea', placeholder: 'Registered Office / Billing Address' }, existing?.address || '');
  const notesIn = el('textarea', { className: 'field-textarea', placeholder: 'Internal notes, retainer terms, GST filing dates' }, existing?.notes || '');

  const saveBtn = el('button', {
    className: 'btn btn-primary',
    onClick: async () => {
      try {
        saveBtn.disabled = true;
        const st = INDIAN_STATES.find((s) => s.code === stateSel.value) || { code: '33', name: 'Tamil Nadu' };
        await saveClient(ctx.ownerUid, {
          name: nameIn.value,
          entityType: entitySel.value,
          contactPerson: contactIn.value,
          phone: phoneIn.value,
          email: emailIn.value,
          gstin: gstinIn.value,
          pan: panIn.value,
          stateCode: st.code,
          stateName: st.name,
          address: addressIn.value,
          notes: notesIn.value,
          active: existing ? existing.active !== false : true,
        }, existing?.id || null);
        closeModal();
        ctx.toast(existing ? 'Client updated and synced.' : 'Client added and synced to mobile.');
      } catch (err) {
        saveBtn.disabled = false;
        ctx.toast(err.message || 'Could not save client.');
      }
    },
  }, existing ? 'Save Client Changes' : 'Add Client');

  showModal(
    existing ? `Edit Client — ${existing.name}` : 'Add New Client',
    el('div', { className: 'form-grid' },
      fieldWrap('Client / Business Name *', nameIn, true),
      fieldWrap('Entity Type', entitySel),
      fieldWrap('Contact Person', contactIn),
      fieldWrap('Phone / WhatsApp', phoneIn),
      fieldWrap('Email Address', emailIn),
      fieldWrap('GSTIN', gstinIn),
      fieldWrap('PAN', panIn),
      fieldWrap('State (Place of Supply)', stateSel, true),
      fieldWrap('Billing Address', addressIn, true),
      fieldWrap('Practice Notes', notesIn, true)
    ),
    [el('button', { className: 'btn', onClick: closeModal }, 'Cancel'), saveBtn]
  );
}

export function openClientLedgerModal(ctx, client) {
  let selectedFy = '';
  const bodyWrap = el('div', {});

  function renderLedgerBody() {
    clearNode(bodyWrap);
    const statement = buildClientLedger(client, ctx.state.invoices, ctx.state.payments, selectedFy);

    const fySel = el('select', {
      className: 'select-input',
      onChange: (ev) => { selectedFy = ev.target.value; renderLedgerBody(); },
    },
      el('option', { value: '', selected: selectedFy === '' }, 'All Financial Years'),
      ...financialYearOptions().map((fy) => el('option', { value: fy, selected: selectedFy === fy }, fy))
    );

    bodyWrap.appendChild(
      el('div', { className: 'toolbar' },
        el('div', {},
          el('div', { style: { fontWeight: '700', fontSize: '15px' } }, client.name),
          el('div', { className: 'muted', style: { fontSize: '12px' } },
            [client.phone, client.email, client.gstin ? `GSTIN: ${client.gstin}` : ''].filter(Boolean).join('  •  ') || 'No contact details'
          )
        ),
        el('div', { style: { display: 'flex', gap: '8px', flexWrap: 'wrap' } },
          fySel,
          el('button', {
            className: 'btn btn-primary btn-sm',
            onClick: () => printClientLedgerDocument(ctx.state.firmProfile, statement),
          }, 'Print / Save PDF'),
          el('button', {
            className: 'btn btn-sm',
            onClick: () => {
              downloadCsv(
                `BSquare_Ledger_${client.name.replace(/[^A-Za-z0-9]/g, '_')}.csv`,
                ['Date', 'Reference', 'Particulars', 'Debit (INR)', 'Credit (INR)', 'Running Balance (INR)'],
                statement.entries.map((e) => [
                  e.date,
                  e.reference,
                  e.particulars,
                  (e.debitPaise / 100).toFixed(2),
                  (e.creditPaise / 100).toFixed(2),
                  (e.runningBalancePaise / 100).toFixed(2),
                ])
              );
              ctx.toast('Client ledger CSV exported.');
            },
          }, 'Export Excel CSV'),
          client.phone
            ? el('button', {
                className: 'btn btn-green btn-sm',
                onClick: () => {
                  const msg = `Dear ${client.contactPerson || client.name},\n\nAccount Statement Summary (${statement.periodLabel}) from *${ctx.state.firmProfile?.firmName || 'B Square and Associates'}*:\n• Total Billed: ${formatInr(statement.totalBilledPaise, false)}\n• Received: ${formatInr(statement.totalReceivedPaise, false)}\n• TDS u/s 194J: ${formatInr(statement.totalTdsPaise, false)}\n• Closing Balance Due: *${formatInr(statement.closingBalancePaise, false)}*`;
                  openWhatsAppWeb(client.phone, msg);
                },
              }, 'WhatsApp Summary')
            : null
        )
      )
    );

    bodyWrap.appendChild(
      el('div', { className: 'kpi-grid' },
        el('div', { className: 'kpi-card' }, el('div', { className: 'kpi-label' }, 'Total Billed'), el('div', { className: 'kpi-value mono' }, formatInr(statement.totalBilledPaise, false))),
        el('div', { className: 'kpi-card' }, el('div', { className: 'kpi-label' }, 'Received'), el('div', { className: 'kpi-value mono', style: { color: '#146c43' } }, formatInr(statement.totalReceivedPaise, false))),
        el('div', { className: 'kpi-card' }, el('div', { className: 'kpi-label' }, 'TDS u/s 194J'), el('div', { className: 'kpi-value mono' }, formatInr(statement.totalTdsPaise, false))),
        el('div', { className: 'kpi-card' }, el('div', { className: 'kpi-label' }, 'Closing Balance'), el('div', { className: 'kpi-value mono', style: { color: statement.closingBalancePaise > 0 ? '#b91c1c' : '#146c43' } }, formatInr(statement.closingBalancePaise, false)))
      )
    );

    bodyWrap.appendChild(
      el('div', { className: 'table-wrap' },
        el('table', {},
          el('thead', {},
            el('tr', {},
              el('th', {}, 'Date'),
              el('th', {}, 'Reference'),
              el('th', {}, 'Particulars'),
              el('th', { className: 'num-col' }, 'Debit'),
              el('th', { className: 'num-col' }, 'Credit'),
              el('th', { className: 'num-col' }, 'Balance')
            )
          ),
          el('tbody', {},
            ...(statement.entries.length
              ? statement.entries.map((e) =>
                  el('tr', {},
                    el('td', {}, formatDisplayDate(e.date)),
                    el('td', { className: 'mono', style: { fontWeight: '600' } }, e.reference),
                    el('td', {}, e.particulars),
                    el('td', { className: 'num-col mono' }, e.debitPaise ? formatInr(e.debitPaise, false) : '—'),
                    el('td', { className: 'num-col mono', style: { color: '#146c43' } }, e.creditPaise ? formatInr(e.creditPaise, false) : '—'),
                    el('td', { className: 'num-col mono', style: { fontWeight: '700' } }, formatInr(e.runningBalancePaise, false))
                  )
                )
              : [el('tr', {}, el('td', { colspan: '6', className: 'empty-state' }, 'No bills or payments recorded in this period.'))])
          )
        )
      )
    );
  }

  renderLedgerBody();

  const footer = [];
  if (ctx.perms.canManageBilling) {
    footer.push(el('button', { className: 'btn', onClick: () => openClientModal(ctx, client) }, 'Edit Client'));
  }
  if (ctx.perms.canRecordPayments) {
    footer.push(el('button', {
      className: 'btn btn-danger',
      onClick: async () => {
        if (!window.confirm(`Delete client "${client.name}"? Existing invoices remain in history.`)) return;
        try {
          await deleteClient(ctx.ownerUid, client.id);
          closeModal();
          ctx.toast('Client deleted.');
        } catch (err) {
          ctx.toast(err.message || 'Delete failed.');
        }
      },
    }, 'Delete Client'));
  }
  footer.push(el('button', { className: 'btn btn-primary', onClick: closeModal }, 'Done'));

  showModal(`Client Ledger — ${client.name}`, bodyWrap, footer, '900px');
}

export function openInvoiceEditorModal(ctx, existing = null) {
  const activeClients = ctx.state.clients.filter((c) => c.active !== false);
  if (!activeClients.length) {
    ctx.toast('Add at least one client first before creating an invoice.');
    return;
  }
  const firm = ctx.state.firmProfile;
  const defaultTaxMode = existing?.taxMode || (firm?.gstEnabled ? 'INTRA_STATE' : 'NON_GST');
  const defaultNumber = existing?.invoiceNumber || formatSerialInvoiceNumber(firm, firm?.nextInvoiceNumber || 1);

  const clientSel = el('select', { className: 'select-input' },
    ...activeClients.map((c) => el('option', { value: c.id, selected: existing?.clientId === c.id }, `${c.name}${c.stateName ? ` (${c.stateName})` : ''}`))
  );
  const invNoIn = el('input', { className: 'field-input mono', value: defaultNumber });
  const fySel = el('select', { className: 'select-input' },
    ...financialYearOptions().map((fy) => el('option', { value: fy, selected: (existing?.financialYear || currentFinancialYear()) === fy }, fy))
  );
  const issueIn = el('input', { className: 'field-input', type: 'date', value: existing?.issueDate || todayIso() });
  const dueIn = el('input', { className: 'field-input', type: 'date', value: existing?.dueDate || addDaysIso(todayIso(), 15) });
  const taxSel = el('select', { className: 'select-input' },
    el('option', { value: 'NON_GST', selected: defaultTaxMode === 'NON_GST' }, 'Non-GST Professional Bill'),
    el('option', { value: 'INTRA_STATE', selected: defaultTaxMode === 'INTRA_STATE' }, 'GST Intra-State (CGST + SGST)'),
    el('option', { value: 'INTER_STATE', selected: defaultTaxMode === 'INTER_STATE' }, 'GST Inter-State (IGST)')
  );
  const discIn = el('input', { className: 'field-input mono', type: 'number', min: '0', step: '0.01', value: paiseToEditable(existing?.discountPaise || 0), placeholder: '0' });
  const notesIn = el('textarea', { className: 'field-textarea', placeholder: 'Payment terms or engagement notes' }, existing?.notes ?? (firm?.defaultPaymentTerms || ''));

  const lines = (existing?.items?.length ? existing.items : [{
    description: '',
    sacCode: '998231',
    period: '',
    quantity: 1,
    ratePaise: 0,
    gstPercent: firm?.gstEnabled ? Number(firm?.defaultGstPercent ?? 18) : 0,
  }]).map((x) => ({ ...x }));

  const reimbursements = (Array.isArray(existing?.reimbursements) ? existing.reimbursements : [])
    .map((x) => ({
      description: x.description || '',
      category: x.category || 'Statutory / Govt Fee',
      referenceNo: x.referenceNo || '',
      amountPaise: Number(x.amountPaise || 0),
    }));

  const linesContainer = el('div', {});
  const reimbContainer = el('div', {});
  const summaryBox = el('div', { className: 'alert-banner alert-gold', style: { marginTop: '12px', marginBottom: '0' } });

  function recalcSummary() {
    clearNode(summaryBox);
    const totals = computeInvoiceTotals(lines, taxSel.value, parseRupeesToPaise(discIn.value), reimbursements);
    const reimbNote = totals.reimbursementPaise > 0
      ? `  •  Reimb. (Non-GST): ${formatInr(totals.reimbursementPaise)}`
      : '';
    summaryBox.appendChild(el('div', {},
      el('div', { style: { fontSize: '12px', fontWeight: '700' } },
        `Taxable Fees: ${formatInr(totals.subtotalPaise)}  •  Tax: ${formatInr(totals.totalTaxPaise)}${reimbNote}`
      ),
      el('div', { className: 'muted', style: { fontSize: '11px' } },
        totals.reimbursementPaise > 0
          ? `${lines.length} fee line(s) + ${totals.reimbursements.length} pure-agent reimbursement(s) (excl. from GST & turnover)`
          : `${lines.length} service line(s) • Synced instantly to Android app`
      )
    ));
    summaryBox.appendChild(el('div', { className: 'mono', style: { fontSize: '20px', fontWeight: '700' } }, formatInr(totals.grandTotalPaise)));
  }

  function renderReimbursements() {
    clearNode(reimbContainer);
    reimbursements.forEach((item, idx) => {
      const rDescIn = el('input', {
        className: 'field-input',
        value: item.description || '',
        placeholder: 'e.g. Income Tax Challan Paid / GST Penalty',
        onInput: (ev) => { item.description = ev.target.value; },
      });
      const rRefIn = el('input', {
        className: 'field-input mono',
        value: item.referenceNo || '',
        placeholder: item.refHint || 'CIN / CPIN / SRN / Ref No.',
        onInput: (ev) => { item.referenceNo = ev.target.value; },
      });
      const rAmtIn = el('input', {
        className: 'field-input mono',
        type: 'number',
        min: '0',
        step: '0.01',
        value: paiseToEditable(item.amountPaise || 0),
        placeholder: 'Amount in ₹',
        onInput: (ev) => { item.amountPaise = parseRupeesToPaise(ev.target.value); recalcSummary(); },
      });

      reimbContainer.appendChild(
        el('div', { className: 'line-item-box', style: { borderColor: '#d7b97d', background: '#fffdf7' } },
          el('div', { style: { display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '8px' } },
            el('strong', { style: { fontSize: '12px', color: '#8a641c' } }, `Reimbursement #${idx + 1} • ${item.category || 'Statutory Fee'} (0% GST / Non-Turnover)`),
            el('button', {
              className: 'btn btn-danger btn-sm',
              type: 'button',
              onClick: () => { reimbursements.splice(idx, 1); renderReimbursements(); recalcSummary(); },
            }, 'Remove')
          ),
          el('div', { className: 'form-grid-3' },
            fieldWrap('Particulars (Govt. / 3rd-Party Payment) *', rDescIn),
            fieldWrap('Challan / CIN / SRN Ref', rRefIn),
            fieldWrap('Amount (₹) *', rAmtIn)
          )
        )
      );
    });
    recalcSummary();
  }

  function renderLines() {
    clearNode(linesContainer);
    lines.forEach((line, idx) => {
      const descIn = el('input', {
        className: 'field-input',
        value: line.description || '',
        placeholder: 'Service description (e.g. Monthly GST Return Filing)',
        onInput: (ev) => { line.description = ev.target.value; },
      });
      const sacIn = el('input', {
        className: 'field-input mono',
        value: line.sacCode || '998231',
        placeholder: 'SAC',
        onInput: (ev) => { line.sacCode = ev.target.value; },
      });
      const periodIn = el('input', {
        className: 'field-input',
        value: line.period || '',
        placeholder: 'e.g. Apr–Jun 2026',
        onInput: (ev) => { line.period = ev.target.value; },
      });
      const qtyIn = el('input', {
        className: 'field-input mono',
        type: 'number',
        min: '1',
        value: String(line.quantity || 1),
        onInput: (ev) => { line.quantity = Math.max(1, Number(ev.target.value || 1)); recalcSummary(); },
      });
      const rateIn = el('input', {
        className: 'field-input mono',
        type: 'number',
        min: '0',
        step: '0.01',
        value: paiseToEditable(line.ratePaise || 0),
        placeholder: 'Fee in ₹',
        onInput: (ev) => { line.ratePaise = parseRupeesToPaise(ev.target.value); recalcSummary(); },
      });
      const gstIn = el('input', {
        className: 'field-input mono',
        type: 'number',
        min: '0',
        max: '28',
        value: String(line.gstPercent ?? 18),
        onInput: (ev) => { line.gstPercent = Math.min(28, Math.max(0, Number(ev.target.value || 0))); recalcSummary(); },
      });

      linesContainer.appendChild(
        el('div', { className: 'line-item-box' },
          el('div', { style: { display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '8px' } },
            el('strong', { style: { fontSize: '12px', color: '#0e2439' } }, `Service Item #${idx + 1}`),
            lines.length > 1
              ? el('button', {
                  className: 'btn btn-danger btn-sm',
                  onClick: () => { lines.splice(idx, 1); renderLines(); recalcSummary(); },
                }, 'Remove')
              : null
          ),
          el('div', { className: 'form-grid' },
            fieldWrap('Service Particulars *', descIn, true),
            fieldWrap('SAC Code', sacIn),
            fieldWrap('Assessment / Filing Period', periodIn)
          ),
          el('div', { className: 'form-grid-3', style: { marginTop: '8px' } },
            fieldWrap('Qty', qtyIn),
            fieldWrap('Fee / Rate (₹) *', rateIn),
            fieldWrap('GST %', gstIn)
          )
        )
      );
    });
    recalcSummary();
  }

  taxSel.addEventListener('change', recalcSummary);
  discIn.addEventListener('input', recalcSummary);
  renderLines();
  renderReimbursements();

  const presetRow = el('div', { className: 'chip-row', style: { marginBottom: '10px' } },
    ...CA_SERVICE_PRESETS.slice(0, 5).map((p) =>
      el('button', {
        className: 'chip',
        type: 'button',
        onClick: () => {
          const target = lines.length === 1 && !lines[0].description && !lines[0].ratePaise ? lines[0] : null;
          const item = {
            description: p.title,
            sacCode: p.sacCode,
            period: '',
            quantity: 1,
            ratePaise: p.rateRupees * 100,
            gstPercent: taxSel.value === 'NON_GST' ? 0 : p.gstPercent,
          };
          if (target) Object.assign(target, item);
          else lines.push(item);
          renderLines();
        },
      }, `+ ${p.title.split('(')[0].trim()}`)
    )
  );

  const reimbPresetRow = el('div', { className: 'chip-row', style: { marginBottom: '8px' } },
    ...REIMBURSEMENT_PRESETS.map((p) =>
      el('button', {
        className: 'chip',
        type: 'button',
        onClick: () => {
          if (reimbursements.length >= 20) {
            ctx.toast('Maximum 20 reimbursement items allowed per invoice.');
            return;
          }
          reimbursements.push({
            description: p.title,
            category: p.category,
            referenceNo: '',
            amountPaise: 0,
            refHint: p.refHint,
          });
          renderReimbursements();
        },
      }, `+ ${p.category}`)
    )
  );

  async function handleSave(status) {
    const client = activeClients.find((c) => c.id === clientSel.value);
    const validLines = lines.filter((l) => l.description.trim() && l.ratePaise > 0);
    if (!validLines.length) {
      ctx.toast('Enter at least one service description with a fee greater than ₹0.');
      return;
    }
    const validReimbursements = reimbursements.filter((r) => r.description.trim() && r.amountPaise > 0);
    try {
      await saveInvoice(ctx.ownerUid, firm, {
        invoiceNumber: invNoIn.value,
        financialYear: fySel.value,
        issueDate: issueIn.value,
        dueDate: dueIn.value,
        taxMode: taxSel.value,
        discountPaise: parseRupeesToPaise(discIn.value),
        notes: notesIn.value,
        items: validLines,
        reimbursements: validReimbursements,
        status,
        reminderEnabled: firm?.defaultReminderEnabled !== false,
        reminderIntervalDays: Number(firm?.defaultReminderIntervalDays || 7),
      }, client, existing);
      closeModal();
      ctx.toast(status === 'DRAFT' ? 'Invoice saved as Draft & synced.' : 'Invoice issued & synced to mobile.');
    } catch (err) {
      ctx.toast(err.message || 'Could not save invoice.');
    }
  }

  showModal(
    existing ? `Edit Invoice ${existing.invoiceNumber}` : 'Create New Invoice',
    [
      el('div', { className: 'form-grid', style: { marginBottom: '14px' } },
        fieldWrap('Client *', clientSel, true),
        fieldWrap('Invoice Number *', invNoIn),
        fieldWrap('Financial Year', fySel),
        fieldWrap('Issue Date', issueIn),
        fieldWrap('Due Date', dueIn),
        fieldWrap('Tax Mode', taxSel),
        fieldWrap('Overall Discount (₹)', discIn)
      ),
      el('div', { style: { fontSize: '12px', fontWeight: '700', color: '#526173', marginBottom: '6px' } }, 'QUICK CA SERVICE PRESETS'),
      presetRow,
      linesContainer,
      el('button', {
        className: 'btn btn-sm',
        type: 'button',
        onClick: () => {
          lines.push({ description: '', sacCode: '998231', period: '', quantity: 1, ratePaise: 0, gstPercent: taxSel.value === 'NON_GST' ? 0 : 18 });
          renderLines();
        },
      }, '+ Add Service Line'),
      el('div', { style: { marginTop: '16px', paddingTop: '12px', borderTop: '1px solid #e6dfd1' } },
        el('div', { style: { fontSize: '12px', fontWeight: '700', color: '#B8892E', marginBottom: '2px' } },
          'REIMBURSEMENT OF EXPENSES (PURE AGENT — NON-GST / EXCLUDED FROM TURNOVER)'
        ),
        el('div', { className: 'muted', style: { fontSize: '11.5px', marginBottom: '8px' } },
          'Direct statutory payments on client’s behalf (Income Tax/GST challans, penalties, ROC/MCA fees). No GST charged & excluded from fee revenue.'
        ),
        reimbPresetRow,
        reimbContainer,
        el('button', {
          className: 'btn btn-sm',
          type: 'button',
          onClick: () => {
            if (reimbursements.length >= 20) return;
            reimbursements.push({ description: '', category: 'Statutory / Govt Fee', referenceNo: '', amountPaise: 0 });
            renderReimbursements();
          },
        }, '+ Add Reimbursement Line')
      ),
      el('div', { style: { marginTop: '12px' } }, fieldWrap('Notes & Terms', notesIn, true)),
      summaryBox,
    ],
    [
      el('button', { className: 'btn', onClick: closeModal }, 'Cancel'),
      el('button', { className: 'btn', onClick: () => handleSave('DRAFT') }, 'Save Draft'),
      el('button', { className: 'btn btn-primary', onClick: () => handleSave('ISSUED') }, existing ? 'Update & Issue' : 'Issue Invoice'),
    ],
    '880px'
  );
}

export function openInvoiceDetailModal(ctx, invoice) {
  const client = ctx.state.clients.find((c) => c.id === invoice.clientId) || null;
  const payments = ctx.state.payments
    .filter((p) => p.invoiceId === invoice.id)
    .sort((a, b) => (b.paymentDate || '').localeCompare(a.paymentDate || ''));
  const bal = invoiceBalancePaise(invoice);
  const settled = Number(invoice.amountPaidPaise || 0) + Number(invoice.tdsDeductedPaise || 0);
  const grand = Math.max(1, Number(invoice.grandTotalPaise || 1));
  const pct = Math.min(100, Math.round((settled / grand) * 100));
  const displayStatus = isInvoiceOverdue(invoice) ? 'OVERDUE' : invoice.status;

  const canPay = ctx.perms.canRecordPayments && (invoice.status === 'ISSUED' || invoice.status === 'PARTIALLY_PAID') && bal > 0;
  const canEdit = ctx.perms.canManageBilling && (invoice.status === 'DRAFT' || invoice.status === 'ISSUED') && settled === 0;
  const canDelete = ctx.perms.canRecordPayments && (invoice.status === 'DRAFT' || invoice.status === 'CANCELLED') && settled === 0;

  const payFormWrap = el('div', { style: { marginTop: '14px' } });
  if (canPay) {
    const amtIn = el('input', { className: 'field-input mono', type: 'number', step: '0.01', value: paiseToEditable(bal), placeholder: 'Received ₹' });
    const tdsIn = el('input', { className: 'field-input mono', type: 'number', step: '0.01', value: '', placeholder: 'TDS u/s 194J ₹' });
    const modeSel = el('select', { className: 'select-input' },
      ...PAYMENT_MODES.map((m) => el('option', { value: m.value }, m.label))
    );
    const refIn = el('input', { className: 'field-input mono', placeholder: 'UTR / Cheque / UPI Ref' });
    const dateIn = el('input', { className: 'field-input', type: 'date', value: todayIso() });
    const noteIn = el('input', { className: 'field-input', placeholder: 'Optional narration' });

    const setPreset = (frac, withTds10 = false) => {
      if (withTds10) {
        const tds = Math.round(Number(invoice.subtotalPaise || 0) * 0.1);
        const rec = Math.max(0, bal - tds);
        amtIn.value = paiseToEditable(rec);
        tdsIn.value = paiseToEditable(tds);
      } else {
        amtIn.value = paiseToEditable(Math.round(bal * frac));
        tdsIn.value = '';
      }
    };

    const submitPayBtn = el('button', {
      className: 'btn btn-green',
      onClick: async () => {
        try {
          submitPayBtn.disabled = true;
          await recordPayment(ctx.ownerUid, invoice, {
            amountReceivedPaise: parseRupeesToPaise(amtIn.value),
            tdsDeductedPaise: parseRupeesToPaise(tdsIn.value),
            paymentMode: modeSel.value,
            referenceNo: refIn.value,
            paymentDate: dateIn.value,
            notes: noteIn.value,
          });
          closeModal();
          ctx.toast('Payment & TDS recorded — synced immediately to Android!');
        } catch (err) {
          submitPayBtn.disabled = false;
          ctx.toast(err.message || 'Could not record payment.');
        }
      },
    }, 'Save Payment & Sync');

    payFormWrap.appendChild(
      el('div', { className: 'card', style: { marginBottom: '0' } },
        el('div', { className: 'card-header' },
          el('h3', { className: 'card-title' }, 'RECORD PARTIAL / FULL PAYMENT & TDS'),
          el('div', { className: 'chip-row' },
            el('button', { className: 'chip', type: 'button', onClick: () => setPreset(0.25) }, '25%'),
            el('button', { className: 'chip', type: 'button', onClick: () => setPreset(0.5) }, '50%'),
            el('button', { className: 'chip', type: 'button', onClick: () => setPreset(1, true) }, 'Full − 10% TDS'),
            el('button', { className: 'chip', type: 'button', onClick: () => setPreset(1, false) }, 'Full Balance')
          )
        ),
        el('div', { className: 'card-body' },
          el('div', { className: 'form-grid-3' },
            fieldWrap('Amount Received (₹)', amtIn),
            fieldWrap('TDS u/s 194J (₹)', tdsIn),
            fieldWrap('Payment Mode', modeSel),
            fieldWrap('Payment Date', dateIn),
            fieldWrap('UTR / Reference', refIn),
            fieldWrap('Notes', noteIn)
          ),
          el('div', { style: { marginTop: '12px', textAlign: 'right' } }, submitPayBtn)
        )
      )
    );
  }

  const body = [
    el('div', { style: { display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: '12px', marginBottom: '12px' } },
      el('div', {},
        el('div', { className: 'mono', style: { fontSize: '16px', fontWeight: '700', color: '#0e2439' } }, invoice.invoiceNumber),
        el('div', { style: { fontWeight: '600', marginTop: '2px' } }, invoice.clientName),
        el('div', { className: 'muted', style: { fontSize: '12px' } },
          `Issued ${formatDisplayDate(invoice.issueDate)}  •  Due ${formatDisplayDate(invoice.dueDate)}  •  ${invoice.financialYear || ''}`
        )
      ),
      el('div', { style: { textAlign: 'right' } },
        el('span', { className: `status-pill status-${displayStatus}` }, displayStatus.replace('_', ' ')),
        el('div', { className: 'mono', style: { fontSize: '20px', fontWeight: '700', marginTop: '4px' } }, formatInr(invoice.grandTotalPaise)),
        bal > 0
          ? el('div', { className: 'mono', style: { fontSize: '12px', color: '#b91c1c', fontWeight: '600' } }, `Balance: ${formatInr(bal)}`)
          : el('div', { style: { fontSize: '12px', color: '#146c43', fontWeight: '600' } }, 'Settled in Full')
      )
    ),
    el('div', { className: 'progress-track' }, el('div', { className: 'progress-fill', style: { width: `${pct}%` } })),
    el('div', { className: 'muted', style: { fontSize: '12px', marginBottom: '14px' } },
      `Settled ${pct}%  •  Received: ${formatInr(invoice.amountPaidPaise || 0)}  •  TDS: ${formatInr(invoice.tdsDeductedPaise || 0)}`
    ),
    el('div', { className: 'toolbar', style: { marginBottom: '14px' } },
      el('div', { style: { display: 'flex', gap: '8px', flexWrap: 'wrap' } },
        el('button', {
          className: 'btn btn-primary btn-sm',
          onClick: () => printInvoiceDocument(ctx.state.firmProfile, invoice),
        }, 'Print / Save A4 PDF'),
        el('button', {
          className: 'btn btn-green btn-sm',
          onClick: async () => {
            const msg = buildInvoiceMessage(ctx.state.firmProfile, invoice, client, bal > 0 && isInvoiceOverdue(invoice));
            openWhatsAppWeb(client?.phone || '', msg);
            if (ctx.perms.canManageBilling && bal > 0 && invoice.status !== 'CANCELLED') {
              try { await logReminderSent(ctx.ownerUid, invoice, client?.email || invoice.clientEmail); } catch { /* noop */ }
              const logs = await logLocalReminderEvent({
                channel: 'WHATSAPP',
                mode: 'MANUAL',
                invoiceNumber: invoice.invoiceNumber,
                clientName: invoice.clientName,
                recipient: client?.phone || 'WhatsApp Picker',
                tone: 'AUTO',
                status: 'OPENED',
              });
              if (logs) ctx.state.reminderLogs = logs;
            }
          },
        }, bal > 0 ? 'WhatsApp Invoice / Reminder' : 'WhatsApp Invoice'),
        el('button', {
          className: 'btn btn-sm',
          onClick: async (ev) => {
            const btn = ev.currentTarget;
            try {
              btn.disabled = true;
              const res = await dispatchSingleInvoiceEmail(ctx, invoice, client, 'AUTO');
              ctx.toast(res.method === 'SMTP' ? `Email sent directly to ${res.to}!` : `Opened email draft for ${res.to}.`);
            } catch (err) {
              ctx.toast(err.message || 'Could not email client.');
            } finally {
              btn.disabled = false;
            }
          },
        }, ctx.state.smtpConfig?.configured ? 'Email Client (Auto SMTP)' : 'Email Client'),
        invoice.status === 'DRAFT' && ctx.perms.canManageBilling
          ? el('button', {
              className: 'btn btn-gold btn-sm',
              onClick: async () => {
                await issueDraftInvoice(ctx.ownerUid, invoice.id);
                closeModal();
                ctx.toast(`Invoice ${invoice.invoiceNumber} issued.`);
              },
            }, 'Issue Draft Now')
          : null,
        ctx.perms.canRecordPayments && (invoice.status === 'PAID' || invoice.status === 'PARTIALLY_PAID') && settled > 0
          ? el('button', {
              className: 'btn btn-danger btn-sm',
              onClick: async () => {
                try {
                  if (payments.length === 1) {
                    const p = payments[0];
                    const amtTxt = formatInr(Number(p.amountReceivedPaise || 0) + Number(p.tdsDeductedPaise || 0));
                    if (!window.confirm(`Undo payment of ${amtTxt} on ${invoice.invoiceNumber}? This deletes the receipt and restores the invoice balance.`)) return;
                    const nextSt = await undoPayment(ctx.ownerUid, invoice, p);
                    closeModal();
                    ctx.toast(`Payment undone — ${invoice.invoiceNumber} is now ${nextSt.replace('_', ' ')}.`);
                  } else {
                    const promptTxt = payments.length > 1
                      ? `Undo all ${payments.length} recorded payment(s) on ${invoice.invoiceNumber} and mark it Unpaid (Issued)?`
                      : `Mark ${invoice.invoiceNumber} as Unpaid (Issued) and restore full balance ${formatInr(invoice.grandTotalPaise)}?`;
                    if (!window.confirm(promptTxt)) return;
                    await resetInvoiceToUnpaid(ctx.ownerUid, invoice, payments);
                    closeModal();
                    ctx.toast(`All payments undone — ${invoice.invoiceNumber} is back to Issued (Unpaid).`);
                  }
                } catch (err) {
                  ctx.toast(err.message || 'Could not undo payment.');
                }
              },
            }, payments.length > 1 ? 'Undo All Payments' : 'Undo Payment')
          : null
      )
    ),
    (isValidUpiId(ctx.state.firmProfile?.upiId) && bal > 0 && invoice.status !== 'CANCELLED')
      ? (() => {
          const firm = ctx.state.firmProfile;
          const upiUri = buildUpiPaymentUri({
            upiId: firm.upiId,
            payeeName: firm.firmName || 'B Square and Associates',
            amountPaise: bal,
            transactionRef: invoice.invoiceNumber,
            transactionNote: `Invoice ${invoice.invoiceNumber} - ${invoice.clientName || ''}`,
          });
          const qrSvg = createQrSvgElement(upiUri, { sizePx: 88, fg: '#0E2439', bg: '#FFFFFF', quietZone: 2 });
          if (!qrSvg) return null;
          return el('div', { className: 'upi-inline-card' },
            el('div', { style: { background: '#fff', border: '1px solid #d8d1c2', borderRadius: '8px', padding: '4px', lineHeight: '0' } }, qrSvg),
            el('div', { style: { flex: '1' } },
              el('div', { style: { fontSize: '11px', fontWeight: '700', color: '#B8892E', letterSpacing: '0.05em' } }, 'DYNAMIC UPI PAYMENT QR (INCLUDED ON A4 PDF)'),
              el('div', { style: { fontSize: '14px', fontWeight: '700', color: '#0e2439', marginTop: '2px' } }, `Scan to pay exact balance: ${formatInr(bal)}`),
              el('div', { className: 'mono muted', style: { fontSize: '12px', marginTop: '2px' } }, `UPI ID: ${firm.upiId.trim()} • Ref: ${invoice.invoiceNumber}`)
            )
          );
        })()
      : null,
    el('div', { className: 'table-wrap', style: { marginBottom: '14px' } },
      el('table', {},
        el('thead', {},
          el('tr', {},
            el('th', {}, 'Particulars'),
            el('th', {}, 'SAC'),
            el('th', { className: 'num-col' }, 'Qty'),
            el('th', { className: 'num-col' }, 'Rate'),
            el('th', { className: 'num-col' }, 'Total')
          )
        ),
        el('tbody', {},
          ...(invoice.items || []).map((it) =>
            el('tr', {},
              el('td', {}, it.description, it.period ? el('div', { className: 'muted', style: { fontSize: '11px' } }, it.period) : null),
              el('td', { className: 'mono' }, it.sacCode || '—'),
              el('td', { className: 'num-col mono' }, String(it.quantity || 1)),
              el('td', { className: 'num-col mono' }, formatInr(it.ratePaise || 0)),
              el('td', { className: 'num-col mono', style: { fontWeight: '600' } }, formatInr(it.totalPaise || 0))
            )
          )
        )
      )
    ),
    (invoiceReimbursementPaise(invoice) > 0 || (invoice.reimbursements || []).length > 0)
      ? el('div', { className: 'card', style: { marginBottom: '14px', borderColor: '#d7b97d' } },
          el('div', { className: 'card-header' },
            el('h3', { className: 'card-title', style: { color: '#8a641c' } }, 'REIMBURSEMENT OF EXPENSES (PURE AGENT — NON-GST / EXCL. TURNOVER)'),
            el('span', { className: 'mono', style: { fontWeight: '700', color: '#8a641c' } }, formatInr(invoiceReimbursementPaise(invoice)))
          ),
          el('div', { className: 'table-wrap' },
            el('table', {},
              el('thead', {},
                el('tr', {},
                  el('th', {}, 'Particulars'),
                  el('th', {}, 'Category'),
                  el('th', {}, 'Challan / Ref No.'),
                  el('th', { className: 'num-col' }, 'Amount (0% GST)')
                )
              ),
              el('tbody', {},
                ...((invoice.reimbursements || []).length
                  ? invoice.reimbursements.map((r) =>
                      el('tr', {},
                        el('td', {}, r.description || ''),
                        el('td', {}, r.category || 'Statutory Fee'),
                        el('td', { className: 'mono' }, r.referenceNo || '—'),
                        el('td', { className: 'num-col mono', style: { fontWeight: '600' } }, formatInr(r.amountPaise || 0))
                      )
                    )
                  : [el('tr', {},
                      el('td', {}, 'Out-of-pocket statutory reimbursements'),
                      el('td', {}, 'Statutory Fee'),
                      el('td', {}, '—'),
                      el('td', { className: 'num-col mono', style: { fontWeight: '600' } }, formatInr(invoiceReimbursementPaise(invoice)))
                    )])
              )
            )
          )
        )
      : null,
    payments.length
      ? el('div', { className: 'card', style: { marginBottom: '12px' } },
          el('div', { className: 'card-header' }, el('h3', { className: 'card-title' }, `PAYMENT RECEIPTS (${payments.length})`)),
          el('div', { className: 'table-wrap' },
            el('table', {},
              el('thead', {},
                el('tr', {},
                  el('th', {}, 'Date'),
                  el('th', {}, 'Mode & Ref'),
                  el('th', { className: 'num-col' }, 'Received'),
                  el('th', { className: 'num-col' }, 'TDS'),
                  el('th', {}, 'Actions')
                )
              ),
              el('tbody', {},
                ...payments.map((p) =>
                  el('tr', {},
                    el('td', {}, formatDisplayDate(p.paymentDate)),
                    el('td', {}, `${p.paymentMode}${p.referenceNo ? ` • ${p.referenceNo}` : ''}`),
                    el('td', { className: 'num-col mono', style: { color: '#146c43', fontWeight: '600' } }, formatInr(p.amountReceivedPaise)),
                    el('td', { className: 'num-col mono' }, formatInr(p.tdsDeductedPaise || 0)),
                    el('td', {},
                      el('div', { style: { display: 'flex', gap: '6px', flexWrap: 'wrap' } },
                        el('button', {
                          className: 'btn btn-sm',
                          onClick: () => printPaymentReceiptDocument(ctx.state.firmProfile, invoice, p),
                        }, 'Print Receipt PDF'),
                        ctx.perms.canRecordPayments && invoice.status !== 'CANCELLED'
                          ? el('button', {
                              className: 'btn btn-danger btn-sm',
                              onClick: async () => {
                                const amtTxt = formatInr(Number(p.amountReceivedPaise || 0) + Number(p.tdsDeductedPaise || 0));
                                if (!window.confirm(`Undo payment receipt of ${amtTxt} (${formatDisplayDate(p.paymentDate)})? This restores the balance due on ${invoice.invoiceNumber}.`)) return;
                                try {
                                  const nextSt = await undoPayment(ctx.ownerUid, invoice, p);
                                  closeModal();
                                  ctx.toast(`Payment undone — ${invoice.invoiceNumber} is now ${nextSt.replace('_', ' ')}.`);
                                } catch (err) {
                                  ctx.toast(err.message || 'Could not undo payment.');
                                }
                              },
                            }, 'Undo')
                          : null
                      )
                    )
                  )
                )
              )
            )
          )
        )
      : null,
    payFormWrap,
  ];

  const footer = [];
  if (canEdit) {
    footer.push(el('button', { className: 'btn', onClick: () => openInvoiceEditorModal(ctx, invoice) }, 'Edit Invoice'));
  }
  if (ctx.perms.canRecordPayments && (invoice.status === 'DRAFT' || invoice.status === 'ISSUED') && settled === 0) {
    footer.push(el('button', {
      className: 'btn btn-danger',
      onClick: async () => {
        if (!window.confirm(`Cancel invoice ${invoice.invoiceNumber}?`)) return;
        await cancelInvoice(ctx.ownerUid, invoice.id);
        closeModal();
        ctx.toast('Invoice cancelled.');
      },
    }, 'Cancel Invoice'));
  }
  if (canDelete) {
    footer.push(el('button', {
      className: 'btn btn-danger',
      onClick: async () => {
        if (!window.confirm(`Permanently delete ${invoice.invoiceNumber}?`)) return;
        await deleteInvoice(ctx.ownerUid, invoice.id);
        closeModal();
        ctx.toast('Invoice deleted.');
      },
    }, 'Delete'));
  }
  footer.push(el('button', { className: 'btn btn-primary', onClick: closeModal }, 'Close'));

  showModal(`Invoice ${invoice.invoiceNumber}`, body, footer, '880px');
}

export function openExpenseModal(ctx, existing = null) {
  const titleIn = el('input', { className: 'field-input', value: existing?.title || '', placeholder: 'e.g. MCA ROC Filing Fee' });
  const catSel = el('select', { className: 'select-input' },
    ...EXPENSE_CATEGORIES.map((c) => el('option', { value: c.value, selected: (existing?.category || 'OFFICE_OVERHEAD') === c.value }, c.label))
  );
  const vendorIn = el('input', { className: 'field-input', value: existing?.vendorName || '', placeholder: 'Vendor / Payee' });
  const clientSel = el('select', { className: 'select-input' },
    el('option', { value: '' }, 'Firm Overhead (No specific client)'),
    ...ctx.state.clients.map((c) => el('option', { value: c.id, selected: existing?.clientId === c.id }, c.name))
  );
  const amtIn = el('input', { className: 'field-input mono', type: 'number', step: '0.01', value: paiseToEditable(existing?.amountPaise || 0), placeholder: 'Total ₹' });
  const gstIn = el('input', { className: 'field-input mono', type: 'number', step: '0.01', value: paiseToEditable(existing?.gstPaise || 0), placeholder: 'GST ₹ (if any)' });
  const dateIn = el('input', { className: 'field-input', type: 'date', value: existing?.expenseDate || todayIso() });
  const modeSel = el('select', { className: 'select-input' },
    ...PAYMENT_MODES.map((m) => el('option', { value: m.value, selected: (existing?.paymentMode || 'UPI') === m.value }, m.label))
  );
  const refIn = el('input', { className: 'field-input mono', value: existing?.referenceNo || '', placeholder: 'Receipt / UTR No.' });
  const notesIn = el('textarea', { className: 'field-textarea', placeholder: 'Expense details' }, existing?.notes || '');

  const saveBtn = el('button', {
    className: 'btn btn-primary',
    onClick: async () => {
      try {
        saveBtn.disabled = true;
        const cl = ctx.state.clients.find((c) => c.id === clientSel.value);
        await saveExpense(ctx.ownerUid, ctx.user, {
          title: titleIn.value,
          category: catSel.value,
          vendorName: vendorIn.value,
          clientId: cl?.id || '',
          clientName: cl?.name || '',
          amountPaise: parseRupeesToPaise(amtIn.value),
          gstPaise: parseRupeesToPaise(gstIn.value),
          expenseDate: dateIn.value,
          paymentMode: modeSel.value,
          referenceNo: refIn.value,
          notes: notesIn.value,
        }, existing);
        closeModal();
        ctx.toast(existing ? 'Expense updated.' : 'Expense logged for Admin approval.');
      } catch (err) {
        saveBtn.disabled = false;
        ctx.toast(err.message || 'Could not save expense.');
      }
    },
  }, existing ? 'Save Expense' : 'Submit Expense');

  const footer = [el('button', { className: 'btn', onClick: closeModal }, 'Cancel')];
  if (existing && existing.status === 'PENDING' && (ctx.perms.isAdmin || existing.submittedByUid === ctx.user.uid)) {
    footer.push(el('button', {
      className: 'btn btn-danger',
      onClick: async () => {
        if (!window.confirm('Delete this pending expense?')) return;
        await deleteExpense(ctx.ownerUid, existing.id);
        closeModal();
        ctx.toast('Expense deleted.');
      },
    }, 'Delete'));
  }
  footer.push(saveBtn);

  showModal(
    existing ? 'Edit Pending Expense' : 'Log New Practice / Client Expense',
    el('div', { className: 'form-grid' },
      fieldWrap('Expense Title *', titleIn, true),
      fieldWrap('Category', catSel),
      fieldWrap('Vendor / Payee', vendorIn),
      fieldWrap('Linked Client', clientSel, true),
      fieldWrap('Total Amount (₹) *', amtIn),
      fieldWrap('GST Included (₹)', gstIn),
      fieldWrap('Date', dateIn),
      fieldWrap('Payment Mode', modeSel),
      fieldWrap('Receipt / Ref No.', refIn, true),
      fieldWrap('Notes', notesIn, true)
    ),
    footer
  );
}

export function openExpenseReviewModal(ctx, expense) {
  const notesIn = el('textarea', { className: 'field-textarea', placeholder: 'Optional approval / rejection remark' });
  const doReview = async (approve) => {
    try {
      await reviewExpense(ctx.ownerUid, ctx.user, expense.id, approve, notesIn.value);
      closeModal();
      ctx.toast(approve ? 'Expense approved and synced.' : 'Expense rejected.');
    } catch (err) {
      ctx.toast(err.message || 'Review failed.');
    }
  };
  showModal(
    'Admin Expense Review',
    [
      el('div', { className: 'card', style: { marginBottom: '12px' } },
        el('div', { className: 'card-body' },
          el('div', { style: { fontWeight: '700', fontSize: '15px' } }, expense.title),
          el('div', { className: 'mono', style: { fontSize: '18px', fontWeight: '700', marginTop: '4px', color: '#0e2439' } }, formatInr(expense.amountPaise)),
          el('div', { className: 'muted', style: { fontSize: '12px', marginTop: '4px' } },
            `Vendor: ${expense.vendorName || '—'} • Date: ${formatDisplayDate(expense.expenseDate)} • Submitted by ${expense.submittedByName || expense.submittedByEmail}`
          )
        )
      ),
      fieldWrap('Admin Remark (Optional)', notesIn, true),
    ],
    [
      el('button', { className: 'btn', onClick: closeModal }, 'Cancel'),
      el('button', { className: 'btn btn-danger', onClick: () => doReview(false) }, 'Reject'),
      el('button', { className: 'btn btn-green', onClick: () => doReview(true) }, 'Approve Expense'),
    ],
    '540px'
  );
}

export function openRetainerModal(ctx, existing = null) {
  const activeClients = ctx.state.clients.filter((c) => c.active !== false);
  if (!activeClients.length) {
    ctx.toast('Add a client first before setting up a recurring retainer.');
    return;
  }
  const firstItem = existing?.items?.[0] || { description: 'Monthly GST & Accounting Retainer', sacCode: '998222', ratePaise: 1200000, gstPercent: 18 };
  const titleIn = el('input', { className: 'field-input', value: existing?.title || '', placeholder: 'e.g. Monthly GST + Accounting Retainer' });
  const clientSel = el('select', { className: 'select-input' },
    ...activeClients.map((c) => el('option', { value: c.id, selected: existing?.clientId === c.id }, c.name))
  );
  const freqSel = el('select', { className: 'select-input' },
    ...RETAINER_FREQUENCIES.map((f) => el('option', { value: f.value, selected: (existing?.frequency || 'MONTHLY') === f.value }, f.label))
  );
  const nextRunIn = el('input', { className: 'field-input', type: 'date', value: existing?.nextRunDate || todayIso() });
  const dueDaysIn = el('input', { className: 'field-input mono', type: 'number', min: '0', max: '90', value: String(existing?.dueDays ?? 15) });
  const descIn = el('input', { className: 'field-input', value: firstItem.description || '', placeholder: 'Line item description' });
  const sacIn = el('input', { className: 'field-input mono', value: firstItem.sacCode || '998222' });
  const feeIn = el('input', { className: 'field-input mono', type: 'number', step: '0.01', value: paiseToEditable(firstItem.ratePaise || 0), placeholder: 'Retainer Fee ₹' });
  const gstIn = el('input', { className: 'field-input mono', type: 'number', min: '0', max: '28', value: String(firstItem.gstPercent ?? 18) });
  const notesIn = el('textarea', { className: 'field-textarea', placeholder: 'Invoice notes carried onto each generated bill' }, existing?.notes || '');

  const saveBtn = el('button', {
    className: 'btn btn-primary',
    onClick: async () => {
      try {
        saveBtn.disabled = true;
        const client = activeClients.find((c) => c.id === clientSel.value);
        await saveRetainer(ctx.ownerUid, {
          title: titleIn.value,
          frequency: freqSel.value,
          nextRunDate: nextRunIn.value,
          dueDays: Number(dueDaysIn.value || 15),
          notes: notesIn.value,
          active: existing ? existing.active !== false : true,
          items: [{
            description: descIn.value || titleIn.value,
            sacCode: sacIn.value || '998222',
            period: '',
            quantity: 1,
            ratePaise: parseRupeesToPaise(feeIn.value),
            gstPercent: Number(gstIn.value || 0),
          }],
        }, client, existing);
        closeModal();
        ctx.toast(existing ? 'Retainer schedule updated.' : 'Recurring retainer created & synced.');
      } catch (err) {
        saveBtn.disabled = false;
        ctx.toast(err.message || 'Could not save retainer.');
      }
    },
  }, existing ? 'Save Schedule' : 'Create Retainer');

  showModal(
    existing ? `Edit Retainer — ${existing.title}` : 'New Recurring Retainer Schedule',
    el('div', { className: 'form-grid' },
      fieldWrap('Retainer Title *', titleIn, true),
      fieldWrap('Client *', clientSel, true),
      fieldWrap('Billing Frequency', freqSel),
      fieldWrap('Next Bill Date', nextRunIn),
      fieldWrap('Due Days After Issue', dueDaysIn),
      fieldWrap('SAC Code', sacIn),
      fieldWrap('Invoice Line Description *', descIn, true),
      fieldWrap('Retainer Fee (₹) *', feeIn),
      fieldWrap('Default GST %', gstIn),
      fieldWrap('Notes', notesIn, true)
    ),
    [el('button', { className: 'btn', onClick: closeModal }, 'Cancel'), saveBtn]
  );
}

export function openTeamMemberModal(ctx, existing = null) {
  const isEditing = Boolean(existing?.memberKey);
  const nameIn = el('input', {
    className: 'field-input',
    value: existing?.displayName || '',
    placeholder: 'e.g. Rajesh Kumar (CA / Audit Staff)',
  });
  const emailIn = el('input', {
    className: 'field-input',
    type: 'email',
    value: existing?.email || '',
    placeholder: 'colleague@gmail.com (for Google Sign-In)',
    disabled: isEditing && Boolean(existing?.email),
  });
  const phoneIn = el('input', {
    className: 'field-input mono',
    value: existing?.phone || '',
    placeholder: '+91 98XXXXXXXX (optional OTP mobile)',
  });
  const roleSel = el('select', { className: 'select-input' },
    ...USER_ROLES.map((r) =>
      el('option', { value: r.value, selected: (existing?.role || 'STAFF') === r.value }, `${r.label} — ${r.summary}`)
    )
  );
  const activeChk = el('input', {
    type: 'checkbox',
    checked: existing ? existing.active !== false : true,
  });

  const powersPreview = el('div', {
    style: {
      marginTop: '12px',
      padding: '12px 14px',
      borderRadius: '12px',
      background: '#fcfaf5',
      border: '1px solid var(--border)',
    },
  });

  function renderPowersPreview() {
    clearNode(powersPreview);
    const meta = getUserRoleMeta(roleSel.value);
    powersPreview.appendChild(
      el('div', { style: { display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '6px', gap: '8px', flexWrap: 'wrap' } },
        el('strong', { style: { fontSize: '12px', color: '#0e2439' } }, `${meta.label} Role Powers`),
        el('span', { className: `role-badge role-${meta.value}` }, meta.label)
      )
    );
    powersPreview.appendChild(
      el('div', { className: 'muted', style: { fontSize: '12px', marginBottom: '8px' } }, meta.summary)
    );
    powersPreview.appendChild(
      el('div', { className: 'power-list' },
        ...meta.powers.map((p) => el('span', { className: 'power-pill' }, `✓ ${p}`))
      )
    );
  }

  roleSel.addEventListener('change', renderPowersPreview);
  renderPowersPreview();

  const saveBtn = el('button', {
    className: 'btn btn-primary',
    onClick: async () => {
      try {
        saveBtn.disabled = true;
        await saveTeamMember(
          ctx.ownerUid,
          ctx.user,
          ctx.state.firmProfile,
          {
            displayName: nameIn.value,
            email: emailIn.value,
            phone: phoneIn.value,
            role: roleSel.value,
            active: activeChk.checked,
          },
          existing?.memberKey || null
        );
        closeModal();
        ctx.toast(isEditing ? 'User role & access updated and synced.' : 'Team user added & synced to mobile.');
      } catch (err) {
        saveBtn.disabled = false;
        ctx.toast(err.message || 'Could not save team member.');
      }
    },
  }, isEditing ? 'Save Role & Access' : 'Grant Access');

  showModal(
    isEditing ? `Edit User — ${existing.displayName || existing.memberKey}` : 'Add Workspace User & Role',
    [
      el('div', { className: 'form-grid' },
        fieldWrap('Full Name *', nameIn, true),
        fieldWrap('Google Email (Desktop & Android Sign-In)', emailIn, true),
        fieldWrap('Mobile Number (Optional OTP)', phoneIn),
        fieldWrap('Assigned Role & Powers *', roleSel),
        el('div', { className: 'field field-full' },
          el('label', { style: { display: 'flex', alignItems: 'center', gap: '8px', cursor: 'pointer' } },
            activeChk,
            'Active Access (Uncheck to temporarily suspend without removing user)'
          )
        )
      ),
      powersPreview,
    ],
    [el('button', { className: 'btn', onClick: closeModal }, 'Cancel'), saveBtn],
    '640px'
  );
}

