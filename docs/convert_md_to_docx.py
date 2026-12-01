import os
import re
import docx
from docx.shared import Inches, Pt, RGBColor
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.enum.table import WD_TABLE_ALIGNMENT, WD_ALIGN_VERTICAL
from docx.oxml import OxmlElement, parse_xml
from docx.oxml.ns import nsdecls, qn

def set_cell_background(cell, fill_hex):
    tcPr = cell._tc.get_or_add_tcPr()
    shd = parse_xml(f'<w:shd {nsdecls("w")} w:fill="{fill_hex}"/>')
    tcPr.append(shd)

def set_cell_margins(cell, top=100, bottom=100, left=150, right=150):
    tcPr = cell._tc.get_or_add_tcPr()
    tcMar = parse_xml(
        f'<w:tcMar {nsdecls("w")}>'
        f'<w:top w:w="{top}" w:type="dxa"/>'
        f'<w:bottom w:w="{bottom}" w:type="dxa"/>'
        f'<w:left w:w="{left}" w:type="dxa"/>'
        f'<w:right w:w="{right}" w:type="dxa"/>'
        f'</w:tcMar>'
    )
    tcPr.append(tcMar)

def add_formatted_text(paragraph, text, base_font="Calibri", base_size=11, base_color=None):
    # Clean links [text](url) -> text
    text = re.sub(r'\[(.*?)\]\((.*?)\)', r'\1', text)
    # Unescape markdown pipes
    text = text.replace(r'\|', '|')
    
    pattern = r'(\*\*.*?\*\*|\*.*?\*|`.*?`)'
    parts = re.split(pattern, text)
    for part in parts:
        if not part:
            continue
        if part.startswith('**') and part.endswith('**') and len(part) >= 4:
            r = paragraph.add_run(part[2:-2])
            r.bold = True
            r.font.name = base_font
            r.font.size = Pt(base_size)
            if base_color:
                r.font.color.rgb = base_color
        elif part.startswith('*') and part.endswith('*') and len(part) >= 2:
            r = paragraph.add_run(part[1:-1])
            r.italic = True
            r.font.name = base_font
            r.font.size = Pt(base_size)
            if base_color:
                r.font.color.rgb = base_color
        elif part.startswith('`') and part.endswith('`') and len(part) >= 2:
            r = paragraph.add_run(part[1:-1])
            r.font.name = 'Consolas'
            r.font.size = Pt(base_size - 1.5)
            r.font.color.rgb = RGBColor(0xA3, 0x15, 0x15)
        else:
            r = paragraph.add_run(part)
            r.font.name = base_font
            r.font.size = Pt(base_size)
            if base_color:
                r.font.color.rgb = base_color

def build_docx(md_path, docx_path, img_dir):
    doc = docx.Document()
    
    # Page setup
    for s in doc.sections:
        s.top_margin = Inches(0.75)
        s.bottom_margin = Inches(0.75)
        s.left_margin = Inches(0.75)
        s.right_margin = Inches(0.75)
        
    # Styles
    primary_color = RGBColor(0x1F, 0x4E, 0x79) # Deep Navy
    secondary_color = RGBColor(0x2E, 0x75, 0xB6) # Steel Blue
    body_color = RGBColor(0x26, 0x26, 0x26)
    
    # 1. Academic Cover Page
    p_inst = doc.add_paragraph()
    p_inst.alignment = WD_ALIGN_PARAGRAPH.CENTER
    r1 = p_inst.add_run("PONDICHERRY UNIVERSITY\n")
    r1.bold = True
    r1.font.name = "Calibri"
    r1.font.size = Pt(18)
    r1.font.color.rgb = primary_color
    
    r2 = p_inst.add_run("School of Engineering and Technology\n")
    r2.font.name = "Calibri"
    r2.font.size = Pt(13)
    r2.font.color.rgb = RGBColor(0x59, 0x59, 0x59)
    
    doc.add_paragraph().paragraph_format.space_before = Pt(36)
    
    p_title = doc.add_paragraph()
    p_title.alignment = WD_ALIGN_PARAGRAPH.CENTER
    r_t1 = p_title.add_run("AADUKALAM\n")
    r_t1.bold = True
    r_t1.font.name = "Calibri"
    r_t1.font.size = Pt(32)
    r_t1.font.color.rgb = primary_color
    
    r_t2 = p_title.add_run("LAN MULTIPLAYER LUDO PLATFORM\n")
    r_t2.bold = True
    r_t2.font.name = "Calibri"
    r_t2.font.size = Pt(16)
    r_t2.font.color.rgb = secondary_color
    
    doc.add_paragraph().paragraph_format.space_before = Pt(24)
    
    p_sub = doc.add_paragraph()
    p_sub.alignment = WD_ALIGN_PARAGRAPH.CENTER
    r_sub = p_sub.add_run("PROJECT DOCUMENTATION\n")
    r_sub.bold = True
    r_sub.font.name = "Calibri"
    r_sub.font.size = Pt(14)
    r_sub.font.color.rgb = primary_color
    
    r_desc = p_sub.add_run("A complete technical guide to installation, features, architecture, networking, game state and testing\n\n")
    r_desc.font.name = "Calibri"
    r_desc.font.size = Pt(11)
    r_desc.font.color.rgb = RGBColor(0x59, 0x59, 0x59)
    
    r_ver = p_sub.add_run("Version 1.0.3  |  Java 21  |  Maven  |  Java Swing  |  AGPL-3.0")
    r_ver.bold = True
    r_ver.font.name = "Calibri"
    r_ver.font.size = Pt(10.5)
    r_ver.font.color.rgb = secondary_color
    
    doc.add_paragraph().paragraph_format.space_before = Pt(60)
    
    p_subm = doc.add_paragraph()
    p_subm.alignment = WD_ALIGN_PARAGRAPH.CENTER
    r_subm = p_subm.add_run("Submitted as a project documentation report\nAcademic Year 2026")
    r_subm.font.name = "Calibri"
    r_subm.font.size = Pt(11)
    r_subm.italic = True
    r_subm.font.color.rgb = RGBColor(0x59, 0x59, 0x59)
    
    doc.add_page_break()
    
    # 2. Parse Markdown
    with open(md_path, 'r', encoding='utf-8') as f:
        lines = f.readlines()
        
    i = 0
    in_code_block = False
    code_lines = []
    code_lang = ""
    
    while i < len(lines):
        line = lines[i].rstrip('\r\n')
        
        # Code block handling
        if line.startswith('```'):
            if not in_code_block:
                in_code_block = True
                code_lang = line[3:].strip()
                code_lines = []
            else:
                in_code_block = False
                # Emit code block
                table = doc.add_table(rows=1, cols=1)
                table.alignment = WD_TABLE_ALIGNMENT.CENTER
                cell = table.cell(0, 0)
                set_cell_background(cell, "F2F2F2")
                set_cell_margins(cell, top=120, bottom=120, left=200, right=200)
                cp = cell.paragraphs[0]
                cp.paragraph_format.space_before = Pt(2)
                cp.paragraph_format.space_after = Pt(2)
                cp.paragraph_format.line_spacing = Pt(13)
                code_text = "\n".join(code_lines)
                r = cp.add_run(code_text)
                r.font.name = "Consolas"
                r.font.size = Pt(9.5)
                r.font.color.rgb = RGBColor(0x20, 0x20, 0x20)
                doc.add_paragraph().paragraph_format.space_after = Pt(4)
            i += 1
            continue
            
        if in_code_block:
            code_lines.append(line)
            i += 1
            continue
            
        # Empty line
        if not line.strip():
            i += 1
            continue
            
        # Frontmatter / Skip title block since cover page has it
        if line.startswith('# Aadukalam') or line.startswith('## LAN Multiplayer Ludo Platform'):
            i += 1
            continue
        if line.startswith('**Project Documentation**') or line.startswith('**Version:**') or line.startswith('**Platform:**') or line.startswith('**Modes:**') or line.startswith('**License:**'):
            i += 1
            continue
        if line.startswith('---'):
            i += 1
            continue
            
        # Blockquote
        if line.startswith('>'):
            p = doc.add_paragraph()
            p.paragraph_format.left_indent = Inches(0.4)
            p.paragraph_format.space_before = Pt(4)
            p.paragraph_format.space_after = Pt(6)
            text = line.lstrip('> ').strip()
            add_formatted_text(p, text, base_font="Calibri", base_size=10.5, base_color=RGBColor(0x59, 0x59, 0x59))
            for run in p.runs:
                run.italic = True
            i += 1
            continue
            
        # Headings
        if line.startswith('# '):
            text = line[2:].strip()
            # If starting major numbered sections, add a slight space
            p = doc.add_paragraph()
            p.paragraph_format.space_before = Pt(16)
            p.paragraph_format.space_after = Pt(6)
            p.paragraph_format.keep_with_next = True
            r = p.add_run(text)
            r.bold = True
            r.font.name = "Calibri"
            r.font.size = Pt(16)
            r.font.color.rgb = primary_color
            i += 1
            continue
            
        if line.startswith('## '):
            text = line[3:].strip()
            p = doc.add_paragraph()
            p.paragraph_format.space_before = Pt(12)
            p.paragraph_format.space_after = Pt(4)
            p.paragraph_format.keep_with_next = True
            r = p.add_run(text)
            r.bold = True
            r.font.name = "Calibri"
            r.font.size = Pt(13)
            r.font.color.rgb = secondary_color
            i += 1
            continue
            
        if line.startswith('### '):
            text = line[4:].strip()
            p = doc.add_paragraph()
            p.paragraph_format.space_before = Pt(8)
            p.paragraph_format.space_after = Pt(3)
            p.paragraph_format.keep_with_next = True
            r = p.add_run(text)
            r.bold = True
            r.font.name = "Calibri"
            r.font.size = Pt(11.5)
            r.font.color.rgb = primary_color
            i += 1
            continue
            
        # Image: ![alt](path)
        img_match = re.match(r'!\[(.*?)\]\((.*?)\)', line.strip())
        if img_match:
            alt, img_rel = img_match.groups()
            img_full = os.path.join(img_dir, os.path.basename(img_rel))
            if os.path.exists(img_full):
                p_img = doc.add_paragraph()
                p_img.alignment = WD_ALIGN_PARAGRAPH.CENTER
                p_img.paragraph_format.space_before = Pt(10)
                p_img.paragraph_format.space_after = Pt(4)
                doc.add_picture(img_full, width=Inches(6.4))
                # Last paragraph added is the picture
                doc.paragraphs[-1].alignment = WD_ALIGN_PARAGRAPH.CENTER
                
                # Caption
                p_cap = doc.add_paragraph()
                p_cap.alignment = WD_ALIGN_PARAGRAPH.CENTER
                p_cap.paragraph_format.space_before = Pt(2)
                p_cap.paragraph_format.space_after = Pt(10)
                r_cap = p_cap.add_run(f"Figure: {alt}")
                r_cap.font.name = "Calibri"
                r_cap.font.size = Pt(9.5)
                r_cap.italic = True
                r_cap.font.color.rgb = RGBColor(0x59, 0x59, 0x59)
            i += 1
            continue
            
        # Table
        if line.startswith('|') and line.endswith('|'):
            table_lines = []
            while i < len(lines) and lines[i].strip().startswith('|') and lines[i].strip().endswith('|'):
                table_lines.append(lines[i].strip())
                i += 1
                
            if len(table_lines) >= 2:
                # Header row
                header_cells = [c.strip() for c in table_lines[0].split('|')[1:-1]]
                # check if line 1 is separator |---|---|
                data_rows_start = 1
                if len(table_lines) > 1 and re.match(r'^\|[\s\-:]+(\|[\s\-:]+)+\|$', table_lines[1]):
                    data_rows_start = 2
                    
                table = doc.add_table(rows=0, cols=len(header_cells))
                table.style = 'Table Grid'
                table.alignment = WD_TABLE_ALIGNMENT.CENTER
                
                # Add Header
                hdr_row = table.add_row()
                hdr_tr = hdr_row._tr.get_or_add_trPr()
                hdr_tr.append(parse_xml(f'<w:tblHeader {nsdecls("w")}/>'))
                
                for col_idx, h_text in enumerate(header_cells):
                    cell = hdr_row.cells[col_idx]
                    set_cell_background(cell, "1F4E79")
                    set_cell_margins(cell, top=100, bottom=100, left=120, right=120)
                    cp = cell.paragraphs[0]
                    cp.paragraph_format.space_before = Pt(2)
                    cp.paragraph_format.space_after = Pt(2)
                    add_formatted_text(cp, h_text, base_font="Calibri", base_size=10, base_color=RGBColor(0xFF, 0xFF, 0xFF))
                    for run in cp.runs:
                        run.bold = True
                        
                # Add Data Rows
                for row_idx, r_line in enumerate(table_lines[data_rows_start:]):
                    r_cells = [c.strip() for c in r_line.split('|')[1:-1]]
                    row = table.add_row()
                    # Alternate background shading
                    bg_color = "F9FAFB" if row_idx % 2 == 1 else "FFFFFF"
                    for col_idx in range(len(header_cells)):
                        cell = row.cells[col_idx]
                        if bg_color != "FFFFFF":
                            set_cell_background(cell, bg_color)
                        set_cell_margins(cell, top=80, bottom=80, left=120, right=120)
                        cp = cell.paragraphs[0]
                        cp.paragraph_format.space_before = Pt(1)
                        cp.paragraph_format.space_after = Pt(1)
                        cell_val = r_cells[col_idx] if col_idx < len(r_cells) else ""
                        add_formatted_text(cp, cell_val, base_font="Calibri", base_size=9.5, base_color=body_color)
                        
                doc.add_paragraph().paragraph_format.space_after = Pt(6)
            continue
            
        # Bullet list
        if line.startswith('- ') or line.startswith('* '):
            text = line[2:].strip()
            p = doc.add_paragraph(style='List Bullet')
            p.paragraph_format.space_before = Pt(1)
            p.paragraph_format.space_after = Pt(2)
            add_formatted_text(p, text, base_font="Calibri", base_size=10.5, base_color=body_color)
            i += 1
            continue
            
        # Numbered list
        num_match = re.match(r'^(\d+)\.\s+(.*)$', line)
        if num_match:
            num, text = num_match.groups()
            p = doc.add_paragraph(style='List Number')
            p.paragraph_format.space_before = Pt(1)
            p.paragraph_format.space_after = Pt(2)
            add_formatted_text(p, text, base_font="Calibri", base_size=10.5, base_color=body_color)
            i += 1
            continue
            
        # Normal paragraph
        p = doc.add_paragraph()
        p.paragraph_format.space_before = Pt(2)
        p.paragraph_format.space_after = Pt(4)
        p.paragraph_format.line_spacing = Pt(14)
        add_formatted_text(p, line.strip(), base_font="Calibri", base_size=10.5, base_color=body_color)
        i += 1

    doc.save(docx_path)
    print("Successfully built docx:", docx_path)

if __name__ == '__main__':
    md_file = 'docs/AADUKALAM_PROJECT_DOCUMENTATION.md'
    docx_file = 'docs/AADUKALAM_PROJECT_DOCUMENTATION.docx'
    img_dir = 'docs'
    build_docx(md_file, docx_file, img_dir)
