// Branded A4 Print / PDF Document Renderers for B Square Windows Companion (Zero innerHTML)

import {
  amountInWordsIndian,
  clearNode,
  el,
  formatDisplayDate,
  formatInr,
  invoiceBalancePaise,
  resolvedHeaderEmail,
  resolvedSignatory,
  todayIso,
} from './utils.js';

function triggerPrint(contentNode) {
  const printRoot = document.getElementById('print-root');
  if (!printRoot) return;
  clearNode(printRoot);
  printRoot.appendChild(contentNode);
  setTimeout(() => window.print(), 60);
}

function buildLetterheadHeader(firm, docTitle, docNumber, dateLabel) {
  const firmName = firm?.firmName || 'B Square and Associates';
  const subtitle = firm?.subtitle || 'Tax & Management Services';
  const email = resolvedHeaderEmail(firm);
  const metaParts = [];
  if (firm?.phone) metaParts.push(`Ph: ${firm.phone}`);
  metaParts.push(`Email: ${email}`);
  if (firm?.gstin) metaParts.push(`GSTIN: ${firm.gstin}`);

  return el('div', { className: 'a4-header' },
    el('div', {},
      el('div', { className: 'serif', style: { fontSize: '20px', fontWeight: '700' } }, firmName),
      el('div', { style: { fontSize: '10px', letterSpacing: '0.1em', color: '#E8CFA0', marginTop: '2px' } }, subtitle.toUpperCase()),
      el('div', { style: { fontSize: '10px', color: '#D6DFEA', marginTop: '6px' } }, metaParts.join('  |  ')),
      firm?.address ? el('div', { style: { fontSize: '10px', color: '#D6DFEA', marginTop: '2px' } }, firm.address) : null
    ),
    el('div', { style: { textAlign: 'right' } },
      el('div', { className: 'serif', style: { fontSize: '18px', fontWeight: '700' } }, docTitle),
      el('div', { className: 'mono', style: { fontSize: '12px', color: '#E8CFA0', marginTop: '4px' } }, docNumber),
      el('div', { style: { fontSize: '10px', color: '#D6DFEA', marginTop: '4px' } }, dateLabel)
    )
  );
}

function buildSignatureBlock(firm) {
  const firmName = firm?.firmName || 'B Square and Associates';
  return el('div', { className: 'a4-sig' },
    el('div', { className: 'muted' }, 'Regards,'),
    el('div', { style: { fontSize: '14px', fontWeight: '700', color: '#0E2439', marginTop: '14px' } }, resolvedSignatory(firm)),
    el('div', { className: 'muted' }, `For ${firmName}`),
    el('div', { style: { fontSize: '10px', color: '#B8892E', marginTop: '2px' } }, resolvedHeaderEmail(firm))
  );
}

export function printInvoiceDocument(firm, invoice) {
  const isGst = invoice.taxMode !== 'NON_GST';
  const docTitle = invoice.invoiceType === 'TAX_INVOICE' ? 'TAX INVOICE' : 'PROFESSIONAL FEE BILL';
  const bal = invoiceBalancePaise(invoice);

  const tableRows = (invoice.items || []).map((item, idx) =>
    el('tr', {},
      el('td', {}, String(idx + 1)),
      el('td', {},
        el('div', { style: { fontWeight: '600' } }, item.description || ''),
        item.period ? el('div', { className: 'muted', style: { fontSize: '10px' } }, `Period: ${item.period}`) : null
      ),
      isGst ? el('td', { className: 'mono' }, item.sacCode || '998231') : null,
      el('td', { className: 'num-col mono' }, String(item.quantity || 1)),
      el('td', { className: 'num-col mono' }, formatInr(item.ratePaise || 0)),
      isGst ? el('td', { className: 'num-col mono' }, `${item.gstPercent || 0}%`) : null,
      el('td', { className: 'num-col mono', style: { fontWeight: '600' } }, formatInr(item.totalPaise || 0))
    )
  );

  const totalsRows = [];
  if (Number(invoice.discountPaise || 0) > 0) {
    totalsRows.push(['Discount', `-${formatInr(invoice.discountPaise)}`]);
  }
  totalsRows.push(['Taxable Value', formatInr(invoice.subtotalPaise || 0)]);
  if (invoice.taxMode === 'INTRA_STATE') {
    totalsRows.push(['CGST', formatInr(invoice.cgstPaise || 0)]);
    totalsRows.push(['SGST', formatInr(invoice.sgstPaise || 0)]);
  } else if (invoice.taxMode === 'INTER_STATE') {
    totalsRows.push(['IGST', formatInr(invoice.igstPaise || 0)]);
  }
  totalsRows.push(['Grand Total', formatInr(invoice.grandTotalPaise || 0), true]);
  if (Number(invoice.amountPaidPaise || 0) > 0) {
    totalsRows.push(['Received', formatInr(invoice.amountPaidPaise)]);
  }
  if (Number(invoice.tdsDeductedPaise || 0) > 0) {
    totalsRows.push(['TDS Deducted u/s 194J', formatInr(invoice.tdsDeductedPaise)]);
  }
  if (bal > 0 && (Number(invoice.amountPaidPaise || 0) > 0 || Number(invoice.tdsDeductedPaise || 0) > 0)) {
    totalsRows.push(['Balance Due', formatInr(bal), true]);
  }

  const sheet = el('div', { className: 'a4-sheet' },
    buildLetterheadHeader(
      firm,
      docTitle,
      invoice.invoiceNumber,
      `Issued: ${formatDisplayDate(invoice.issueDate)}  •  Due: ${formatDisplayDate(invoice.dueDate)}`
    ),
    el('div', { className: 'a4-body' },
      el('div', { style: { display: 'flex', justifyContent: 'space-between', marginBottom: '14px' } },
        el('div', {},
          el('div', { style: { fontSize: '10px', fontWeight: '700', color: '#B8892E' } }, 'BILL TO'),
          el('div', { style: { fontSize: '14px', fontWeight: '700', marginTop: '2px' } }, invoice.clientName),
          invoice.clientGstin ? el('div', { className: 'mono' }, `GSTIN: ${invoice.clientGstin}`) : null,
          invoice.clientPan ? el('div', { className: 'mono' }, `PAN: ${invoice.clientPan}`) : null,
          invoice.clientAddress ? el('div', { className: 'muted' }, invoice.clientAddress) : null,
          invoice.clientStateName ? el('div', { className: 'muted' }, `Place of Supply: ${invoice.clientStateName} (${invoice.clientStateCode || ''})`) : null
        ),
        el('div', { style: { textAlign: 'right' } },
          el('div', { style: { fontWeight: '700', color: '#0E2439' } }, invoice.financialYear || ''),
          el('div', { className: 'muted' }, `Status: ${invoice.status}`),
          el('div', { className: 'muted' }, isGst ? invoice.taxMode.replace('_', ' ') : 'Non-GST Professional Bill')
        )
      ),
      el('table', { className: 'a4-table' },
        el('thead', {},
          el('tr', {},
            el('th', {}, '#'),
            el('th', {}, 'Particulars of Services'),
            isGst ? el('th', {}, 'SAC') : null,
            el('th', { className: 'num-col' }, 'Qty'),
            el('th', { className: 'num-col' }, 'Rate'),
            isGst ? el('th', { className: 'num-col' }, 'GST') : null,
            el('th', { className: 'num-col' }, 'Amount')
          )
        ),
        el('tbody', {}, ...tableRows)
      ),
      el('div', { style: { marginTop: '10px', fontWeight: '600' } },
        `Amount in Words: ${amountInWordsIndian(invoice.grandTotalPaise || 0)}`
      ),
      el('table', { className: 'a4-table a4-totals' },
        el('tbody', {},
          ...totalsRows.map(([lbl, val, bold]) =>
            el('tr', { style: bold ? { background: '#F6ECD4', fontWeight: '700' } : null },
              el('td', {}, lbl),
              el('td', { className: 'num-col mono' }, val)
            )
          )
        )
      ),
      (firm?.bankName || firm?.upiId)
        ? el('div', { style: { marginTop: '16px', padding: '10px 12px', border: '1px solid #D8D1C2', borderRadius: '6px' } },
            el('div', { style: { fontSize: '10px', fontWeight: '700', color: '#B8892E', marginBottom: '4px' } }, 'REMITTANCE & BANK DETAILS'),
            firm?.bankName ? el('div', {}, `Bank: ${firm.bankName}  •  A/c No.: ${firm.accountNo || ''}  •  IFSC: ${firm.ifscCode || ''}`) : null,
            firm?.upiId ? el('div', { className: 'mono', style: { marginTop: '2px' } }, `UPI ID: ${firm.upiId}`) : null
          )
        : null,
      invoice.notes ? el('div', { className: 'muted', style: { marginTop: '12px' } }, `Notes: ${invoice.notes}`) : null,
      buildSignatureBlock(firm)
    )
  );
  triggerPrint(sheet);
}

export function printPaymentReceiptDocument(firm, invoice, payment) {
  const settled = Number(payment.amountReceivedPaise || 0) + Number(payment.tdsDeductedPaise || 0);
  const receiptNo = `RCP-${(invoice.invoiceNumber || '').slice(-4).replace(/[^A-Za-z0-9]/g, '')}-${(payment.id || '001').slice(-6).toUpperCase()}`;

  const sheet = el('div', { className: 'a4-sheet' },
    buildLetterheadHeader(firm, 'PAYMENT RECEIPT', receiptNo, `Date: ${formatDisplayDate(payment.paymentDate)}`),
    el('div', { className: 'a4-body' },
      el('div', { style: { padding: '14px', background: '#E6F4EC', border: '1px solid #146C43', borderRadius: '8px', marginBottom: '16px' } },
        el('div', { style: { fontSize: '10px', fontWeight: '700', color: '#146C43' } }, 'PAYMENT ACKNOWLEDGEMENT'),
        el('div', { style: { fontSize: '15px', fontWeight: '700', marginTop: '4px' } },
          `Received ${formatInr(settled)} with thanks from ${invoice.clientName}`
        ),
        el('div', { className: 'muted', style: { marginTop: '4px' } }, amountInWordsIndian(settled))
      ),
      el('table', { className: 'a4-table' },
        el('tbody', {},
          el('tr', {}, el('td', { style: { fontWeight: '600' } }, 'Against Invoice'), el('td', { className: 'mono' }, invoice.invoiceNumber)),
          el('tr', {}, el('td', { style: { fontWeight: '600' } }, 'Payment Mode'), el('td', {}, payment.paymentMode)),
          el('tr', {}, el('td', { style: { fontWeight: '600' } }, 'Amount Received (Bank / Cash)'), el('td', { className: 'num-col mono' }, formatInr(payment.amountReceivedPaise))),
          Number(payment.tdsDeductedPaise || 0) > 0
            ? el('tr', {}, el('td', { style: { fontWeight: '600' } }, 'TDS Deducted (u/s 194J)'), el('td', { className: 'num-col mono' }, formatInr(payment.tdsDeductedPaise)))
            : null,
          el('tr', { style: { background: '#F6ECD4', fontWeight: '700' } },
            el('td', {}, 'Total Settled'),
            el('td', { className: 'num-col mono' }, formatInr(settled))
          ),
          el('tr', {}, el('td', { style: { fontWeight: '600' } }, 'Reference / UTR'), el('td', { className: 'mono' }, payment.referenceNo || '—')),
          el('tr', {}, el('td', { style: { fontWeight: '600' } }, 'Remaining Invoice Balance'), el('td', { className: 'num-col mono' }, formatInr(invoiceBalancePaise(invoice)))),
          payment.notes ? el('tr', {}, el('td', { style: { fontWeight: '600' } }, 'Narration'), el('td', {}, payment.notes)) : null
        )
      ),
      buildSignatureBlock(firm)
    )
  );
  triggerPrint(sheet);
}

export function printClientLedgerDocument(firm, statement) {
  const sheet = el('div', { className: 'a4-sheet' },
    buildLetterheadHeader(
      firm,
      'CLIENT ACCOUNT STATEMENT',
      statement.periodLabel,
      `Generated: ${formatDisplayDate(todayIso())}`
    ),
    el('div', { className: 'a4-body' },
      el('div', { style: { marginBottom: '14px' } },
        el('div', { style: { fontSize: '10px', fontWeight: '700', color: '#B8892E' } }, 'STATEMENT FOR'),
        el('div', { style: { fontSize: '16px', fontWeight: '700' } }, statement.client.name),
        el('div', { className: 'muted' }, [
          statement.client.gstin ? `GSTIN: ${statement.client.gstin}` : '',
          statement.client.pan ? `PAN: ${statement.client.pan}` : '',
          statement.client.phone ? `Ph: ${statement.client.phone}` : '',
        ].filter(Boolean).join('  •  '))
      ),
      el('table', { className: 'a4-table', style: { marginBottom: '16px' } },
        el('tbody', {},
          el('tr', {},
            el('td', {}, `Total Billed: ${formatInr(statement.totalBilledPaise, false)}`),
            el('td', {}, `Received: ${formatInr(statement.totalReceivedPaise, false)}`),
            el('td', {}, `TDS u/s 194J: ${formatInr(statement.totalTdsPaise, false)}`),
            el('td', { style: { fontWeight: '700' } }, `Closing Balance: ${formatInr(statement.closingBalancePaise, false)}`)
          )
        )
      ),
      el('table', { className: 'a4-table' },
        el('thead', {},
          el('tr', {},
            el('th', {}, 'Date'),
            el('th', {}, 'Reference'),
            el('th', {}, 'Particulars'),
            el('th', { className: 'num-col' }, 'Debit (₹)'),
            el('th', { className: 'num-col' }, 'Credit (₹)'),
            el('th', { className: 'num-col' }, 'Balance (₹)')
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
                  el('td', { className: 'num-col mono' }, e.creditPaise ? formatInr(e.creditPaise, false) : '—'),
                  el('td', { className: 'num-col mono', style: { fontWeight: '700' } }, formatInr(e.runningBalancePaise, false))
                )
              )
            : [el('tr', {}, el('td', { colspan: '6', style: { textAlign: 'center' } }, 'No ledger entries in this period.'))])
        )
      ),
      buildSignatureBlock(firm)
    )
  );
  triggerPrint(sheet);
}
