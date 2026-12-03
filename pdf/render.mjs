import { readFileSync } from 'node:fs';
import { generate } from '@pdfme/generator';
import { image, text } from '@pdfme/schemas';

const teal = '#155e63';
const ink = '#172a2a';

function field(name, y, height, fontSize = 11, fontColor = ink, x = 18, width = 174) {
  return { name, type: 'text', position: { x, y }, width, height, fontSize, fontColor, lineHeight: 1.25 };
}

function section(name, content, y) {
  return {
    ...field(name, y, 9, 11, '#ffffff'), readOnly: true, content, backgroundColor: teal,
    padding: { top: 1.6, right: 3, bottom: 0, left: 3 }
  };
}

function detail(name, y, x = 18, width = 85) {
  return {
    ...field(name, y, 21, 10, ink, x, width), backgroundColor: '#eff7f6',
    dynamicFontSize: { min: 9, max: 10, fit: 'vertical' },
    padding: { top: 1.5, right: 2, bottom: 0, left: 2 }
  };
}

const template = {
  basePdf: {
    width: 210,
    height: 297,
    padding: [55, 18, 63, 18],
    staticSchema: [
      {
        name: 'brand-logo', type: 'image', position: { x: 18, y: 12 }, width: 69, height: 37.64,
        readOnly: true, content: '{logo}'
      },
      { ...field('document-title', 13, 12, 23, teal, 93, 99), readOnly: true, content: 'Receita médica' },
      {
        ...field('clinic-header', 28, 24, 12, ink, 93, 99), readOnly: true, content: '{clinic}',
        dynamicFontSize: { min: 9, max: 12, fit: 'vertical' }
      },
      section('physician-section', 'Médico prescritor', 238),
      { ...field('physician-footer', 249, 27, 10), readOnly: true, content: '{physician}' },
      {
        ...field('signature-footer', 280, 10, 9, '#852d2d'),
        readOnly: true,
        backgroundColor: '#fff1eb',
        padding: { top: 1.7, right: 3, bottom: 0, left: 3 },
        content: 'Cópia sem assinatura digital. Sem validade para dispensação.'
      }
    ]
  },
  schemas: [[
    section('patient-section', 'Dados da paciente', 56),
    field('metadata', 68, 21),
    section('medicine-section', '{medicineSection}', 91),
    { ...field('drug', 103, 14, 14, teal), dynamicFontSize: { min: 9, max: 14, fit: 'vertical' } },
    { ...field('strength', 118, 13), dynamicFontSize: { min: 9, max: 11, fit: 'vertical' } },
    detail('dose', 134),
    detail('route', 134, 107),
    detail('frequency', 157),
    detail('duration', 157, 107),
    detail('quantity', 180, 18, 174),
    { ...field('instructions', 205, 13, 11), overflow: 'expand' }
  ]]
};

const issueDate = new Intl.DateTimeFormat('pt-BR', {
  dateStyle: 'short', timeStyle: 'short', timeZone: 'America/Fortaleza'
});
const compact = (value) => value.replace(/\s+/g, ' ').trim();

async function renderPrescription(prescription, logo) {
  const inputs = prescription.medications.map((drug, index) => ({
    medicineSection: `Medicamento ${index + 1} de ${prescription.medications.length}`,
    logo,
    clinic: compact(prescription.clinicName),
    metadata: compact(prescription.patientName) + '\nEmitida em ' + issueDate.format(new Date(prescription.issuedAt)) +
      ' · Telemedicina',
    drug: compact(drug.medicine),
    strength: 'Apresentação ou concentração: ' + compact(drug.strength),
    dose: 'Dose\n' + compact(drug.dose),
    route: 'Via de administração\n' + compact(drug.route),
    frequency: 'Frequência\n' + compact(drug.frequency),
    duration: 'Duração\n' + compact(drug.duration),
    quantity: 'Quantidade\n' + compact(drug.quantity),
    instructions: drug.instructions.trim() ? 'Orientações adicionais\n' + drug.instructions.replace(/\r\n?/g, '\n').trim() : '',
    physician: compact(prescription.physicianName) +
      '\nCRM-' + prescription.registrationRegion + ' ' + compact(prescription.registration) +
      '\nReferência da receita: ' + prescription.id
  }));
  return generate({ template, inputs, plugins: { image, text } });
}


const { prescription, logo } = JSON.parse(readFileSync(0, 'utf8'));
process.stdout.write(await renderPrescription(prescription, logo));
