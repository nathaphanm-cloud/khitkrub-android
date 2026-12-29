// Copyright 2026 KhitKrub Android Contributors
// Licensed under the Apache License, Version 2.0

//! UniFFI bridge between the KhitKrub spreadsheet engine (GridCraft) and the Android app.
//! Every edit goes through the engine's commands (`execute`), as the desktop app's ribbon does;
//! the grid reads cells a viewport at a time.

use std::sync::Mutex;

use gridcraft_engine::core::{CellRef, Value};
use gridcraft_engine::model::style::{HAlign, Underline, VAlign};
use gridcraft_engine::{DocState, Session, Trust, display, io};
use serde_json::{Value as Json, json};

uniffi::setup_scaffolding!();

#[derive(Debug, uniffi::Error)]
#[uniffi(flat_error)]
pub enum KhitKrubError {
    PasswordRequired,
    Failed { message: String },
}

impl std::fmt::Display for KhitKrubError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            Self::PasswordRequired => write!(f, "ต้องใส่รหัสผ่านเพื่อเปิดไฟล์นี้"),
            Self::Failed { message } => write!(f, "{message}"),
        }
    }
}

impl std::error::Error for KhitKrubError {}

fn failed(e: impl std::fmt::Display) -> KhitKrubError {
    KhitKrubError::Failed { message: e.to_string() }
}

/// One drawn cell: its shown text and the style the grid needs.
#[derive(Debug, Clone, uniffi::Record)]
pub struct CellView {
    pub row: u32,
    pub col: u32,
    pub text: String,
    pub bold: bool,
    pub italic: bool,
    pub underline: bool,
    pub strike: bool,
    pub font_size: f32,
    /// 0xRRGGBB, or -1 for automatic.
    pub color: i32,
    pub fill: i32,
    /// "l", "c", "r" (general resolves by value type).
    pub align: String,
    /// "t", "m", "b".
    pub valign: String,
    pub wrap: bool,
    /// Merged area this cell starts (rows, cols), 1×1 if none.
    pub row_span: u32,
    pub col_span: u32,
    /// The cell is covered by another cell's merge and is not drawn.
    pub hidden_by_merge: bool,
    pub border_left: BorderSide,
    pub border_right: BorderSide,
    pub border_top: BorderSide,
    pub border_bottom: BorderSide,
    /// Conditional formatting data bar: fraction of the width (-1: none), colour.
    pub bar: f32,
    pub bar_color: i32,
    /// Conditional formatting icon: set name ("3Arrows", "3TrafficLights1"…) and index (0 = lowest), or "".
    pub icon_set: String,
    pub icon: u32,
}

/// One edge of a cell: width in sheet pixels (0: none), colour, and dash (0 solid, 1 dashed, 2 dotted, 3 double).
#[derive(Debug, Clone, Copy, uniffi::Record)]
pub struct BorderSide {
    pub width: f32,
    pub color: i32,
    pub dash: u8,
}

const NO_BORDER: BorderSide = BorderSide { width: 0.0, color: -1, dash: 0 };

fn side(b: &gridcraft_engine::model::style::BorderLine, theme: &gridcraft_engine::model::Theme) -> BorderSide {
    use gridcraft_engine::model::style::BorderStyle as S;
    if b.is_none() {
        return NO_BORDER;
    }
    let dash = match b.style {
        S::Dashed | S::MediumDashed | S::DashDot | S::MediumDashDot | S::DashDotDot | S::MediumDashDotDot | S::SlantDashDot => 1,
        S::Dotted | S::Hair => 2,
        S::Double => 3,
        _ => 0,
    };
    BorderSide { width: b.style.width(), color: rgb(&b.color, theme), dash }
}

/// A chart or picture floating over the sheet, in sheet pixels (96 per inch) from the sheet's top-left.
#[derive(Debug, Clone, uniffi::Record)]
pub struct SheetObject {
    /// "chart" or "image".
    pub kind: String,
    /// Index in the sheet's charts or images.
    pub index: u32,
    pub row: u32,
    pub col: u32,
    pub dx: f32,
    pub dy: f32,
    pub width: f32,
    pub height: f32,
}

/// One drawing step of a chart, in chart points (0,0 top-left).
/// kind: "rect" (x,y,w,h in pts[0..4], radius), "line" (pts), "polygon" (pts), "wedge"
/// (pts = cx, cy, r_outer, r_inner, a0, a1; radians, 0 = 12 o'clock, clockwise), "circle"
/// (pts = cx, cy, r), "text" (pts = x, y; text, size, bold, align l/c/r, valign t/m/b, rotation).
#[derive(Debug, Clone, uniffi::Record)]
pub struct DrawOp {
    pub kind: String,
    pub pts: Vec<f32>,
    /// ARGB as i64 so a full alpha fits; -1 none.
    pub fill: i64,
    pub stroke: i64,
    pub stroke_width: f32,
    pub dash: bool,
    pub radius: f32,
    pub text: String,
    pub size: f32,
    pub bold: bool,
    pub align: String,
    pub valign: String,
    pub rotation: f32,
}

fn argb(c: [u8; 4]) -> i64 {
    ((c[3] as i64) << 24) | ((c[0] as i64) << 16) | ((c[1] as i64) << 8) | c[2] as i64
}

fn op(kind: &str, pts: Vec<f32>) -> DrawOp {
    DrawOp { kind: kind.into(), pts, fill: -1, stroke: -1, stroke_width: 0.0, dash: false, radius: 0.0, text: String::new(), size: 0.0, bold: false, align: "l".into(), valign: "t".into(), rotation: 0.0 }
}

fn draw_ops(prims: &[gridcraft_chart::Prim]) -> Vec<DrawOp> {
    use gridcraft_chart::{HAlign as H, Prim, VAlign as V};
    let stroke = |o: &mut DrawOp, s: &Option<([u8; 4], f32)>| {
        if let Some((c, w)) = s {
            o.stroke = argb(*c);
            o.stroke_width = *w;
        }
    };
    prims
        .iter()
        .map(|p| match p {
            Prim::Rect { x, y, w, h, fill, stroke: s, radius } => {
                let mut o = op("rect", vec![*x, *y, *w, *h]);
                o.fill = fill.map_or(-1, argb);
                stroke(&mut o, s);
                o.radius = *radius;
                o
            }
            Prim::Line { pts, color, width, dash } => {
                let mut o = op("line", pts.iter().flat_map(|p| [p[0], p[1]]).collect());
                o.stroke = argb(*color);
                o.stroke_width = *width;
                o.dash = *dash;
                o
            }
            Prim::Polygon { pts, fill, stroke: s } => {
                let mut o = op("polygon", pts.iter().flat_map(|p| [p[0], p[1]]).collect());
                o.fill = argb(*fill);
                stroke(&mut o, s);
                o
            }
            Prim::Wedge { cx, cy, r_outer, r_inner, a0, a1, fill, stroke: s } => {
                let mut o = op("wedge", vec![*cx, *cy, *r_outer, *r_inner, *a0, *a1]);
                o.fill = argb(*fill);
                stroke(&mut o, s);
                o
            }
            Prim::Circle { cx, cy, r, fill, stroke: s } => {
                let mut o = op("circle", vec![*cx, *cy, *r]);
                o.fill = fill.map_or(-1, argb);
                stroke(&mut o, s);
                o
            }
            Prim::Text { x, y, text, size, color, bold, align, valign, rotation } => {
                let mut o = op("text", vec![*x, *y]);
                o.text = text.clone();
                o.size = *size;
                o.fill = argb(*color);
                o.bold = *bold;
                o.align = match align { H::Left => "l", H::Center => "c", H::Right => "r" }.into();
                o.valign = match valign { V::Top => "t", V::Middle => "m", V::Bottom => "b" }.into();
                o.rotation = *rotation;
                o
            }
        })
        .collect()
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct SelectionInfo {
    pub active_row: u32,
    pub active_col: u32,
    pub start_row: u32,
    pub start_col: u32,
    pub end_row: u32,
    pub end_col: u32,
    pub name: String,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FormatState {
    pub bold: bool,
    pub italic: bool,
    pub underline: bool,
    pub strike: bool,
    pub wrap: bool,
    pub align: String,
    pub font_name: String,
    pub font_size: f32,
    pub num_fmt: String,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct DocInfo {
    pub title: String,
    pub dirty: bool,
    pub can_undo: bool,
    pub can_redo: bool,
    pub sheet_names: Vec<String>,
    pub active_sheet: u32,
    pub max_row: u32,
    pub max_col: u32,
}

fn rgb(c: &gridcraft_engine::model::style::Color, theme: &gridcraft_engine::model::Theme) -> i32 {
    match c.resolve(theme) {
        Some([r, g, b]) => ((r as i32) << 16) | ((g as i32) << 8) | b as i32,
        None => -1,
    }
}

#[derive(uniffi::Object)]
pub struct KhitKrubDocument {
    session: Mutex<Session>,
}

impl KhitKrubDocument {
    fn with<R>(&self, f: impl FnOnce(&mut Session) -> R) -> R {
        let mut s = self.session.lock().unwrap_or_else(|p| p.into_inner());
        f(&mut s)
    }
}

#[uniffi::export]
impl KhitKrubDocument {
    /// A new blank workbook.
    #[uniffi::constructor]
    pub fn new_blank() -> std::sync::Arc<Self> {
        let mut s = Session::new();
        s.new_workbook();
        std::sync::Arc::new(Self { session: Mutex::new(s) })
    }

    /// One of the engine's samples: "budget", "sales", "grades", "thai".
    #[uniffi::constructor]
    pub fn new_sample(name: String) -> Result<std::sync::Arc<Self>, KhitKrubError> {
        let mut s = Session::new();
        s.execute("file.new", json!({"sample": name})).map_err(failed)?;
        Ok(std::sync::Arc::new(Self { session: Mutex::new(s) }))
    }

    /// Opens a file's bytes; `name` gives the format by its extension (.xlsx, .xls, .ods, .csv…).
    #[uniffi::constructor]
    pub fn open(name: String, bytes: Vec<u8>, password: Option<String>) -> Result<std::sync::Arc<Self>, KhitKrubError> {
        let (wb, _warnings) = io::open_bytes_with_password(&name, &bytes, password.as_deref()).map_err(|e| {
            let m = e.to_string();
            if password.is_none() && (m.contains("password") || m.contains("encrypted")) { KhitKrubError::PasswordRequired } else { failed(m) }
        })?;
        let mut s = Session::new();
        let title = name.rsplit('/').next().unwrap_or(&name).to_string();
        s.add_document(DocState::from_saved(wb, None, title, Trust::Local));
        Ok(std::sync::Arc::new(Self { session: Mutex::new(s) }))
    }

    /// The workbook as a file named `name` (format by extension: .xlsx, .csv, .pdf, .html…).
    /// Marks it saved when `mark_saved`.
    pub fn save(&self, name: String, mark_saved: bool) -> Result<Vec<u8>, KhitKrubError> {
        self.with(|s| {
            let d = s.doc_mut().map_err(failed)?;
            let bytes = io::save_bytes(&d.wb, &name).map_err(failed)?;
            if mark_saved && (name.ends_with(".xlsx") || name.ends_with(".xlsm")) {
                d.saved = d.wb.clone();
                d.title = name.rsplit('/').next().unwrap_or(&name).to_string();
            }
            Ok(bytes)
        })
    }

    /// Runs any engine command (the same ids as the desktop ribbon: `cell.set`, `home.bold`,
    /// `edit.undo`…) with JSON parameters; returns its JSON result.
    pub fn execute(&self, id: String, params_json: String) -> Result<String, KhitKrubError> {
        let params: Json = if params_json.trim().is_empty() { json!({}) } else { serde_json::from_str(&params_json).map_err(failed)? };
        self.with(|s| s.execute(&id, params).map(|r| r.to_string()).map_err(failed))
    }

    pub fn set_cell(&self, row: u32, col: u32, input: String) -> Result<(), KhitKrubError> {
        let a1 = CellRef { row, col }.a1();
        self.with(|s| s.execute("cell.set", json!({"cell": a1, "input": input})).map(|_| ()).map_err(failed))
    }

    /// Selects from (r0,c0) to (r1,c1), the active cell at (r0,c0).
    pub fn select(&self, r0: u32, c0: u32, r1: u32, c1: u32) -> Result<(), KhitKrubError> {
        let a = CellRef { row: r0, col: c0 }.a1();
        let b = CellRef { row: r1, col: c1 }.a1();
        let range = if a == b { a.clone() } else { format!("{a}:{b}") };
        self.with(|s| s.execute("selection.set", json!({"range": range, "active": a})).map(|_| ()).map_err(failed))
    }

    pub fn selection(&self) -> SelectionInfo {
        self.with(|s| {
            let Some(d) = s.active() else {
                return SelectionInfo { active_row: 0, active_col: 0, start_row: 0, start_col: 0, end_row: 0, end_col: 0, name: "A1".into() };
            };
            let sel = &d.selection;
            let r = sel.ranges.last().copied().unwrap_or(gridcraft_engine::core::RangeRef { start: sel.active, end: sel.active });
            let (r0, r1) = (r.start.row.min(r.end.row), r.start.row.max(r.end.row));
            let (c0, c1) = (r.start.col.min(r.end.col), r.start.col.max(r.end.col));
            let name = if r0 == r1 && c0 == c1 { sel.active.a1() } else { format!("{}:{}", CellRef { row: r0, col: c0 }.a1(), CellRef { row: r1, col: c1 }.a1()) };
            SelectionInfo { active_row: sel.active.row, active_col: sel.active.col, start_row: r0, start_col: c0, end_row: r1, end_col: c1, name }
        })
    }

    /// What the formula bar shows for a cell (its formula, or its value as typed).
    pub fn edit_text(&self, row: u32, col: u32) -> String {
        self.with(|s| {
            let Some(d) = s.active() else { return String::new() };
            let Some(sheet) = d.wb.sheet(d.sheet_index()) else { return String::new() };
            display::edit_text(&d.wb, sheet, CellRef { row, col })
        })
    }

    pub fn info(&self) -> DocInfo {
        self.with(|s| {
            let Some(d) = s.active() else {
                return DocInfo { title: String::new(), dirty: false, can_undo: false, can_redo: false, sheet_names: vec![], active_sheet: 0, max_row: 0, max_col: 0 };
            };
            let used = d.wb.sheet(d.sheet_index()).and_then(|sh| sh.used_range());
            DocInfo {
                title: d.display_title(),
                dirty: d.is_dirty(),
                can_undo: !d.undo.is_empty(),
                can_redo: !d.redo.is_empty(),
                sheet_names: d.wb.sheets.iter().map(|sh| sh.name.clone()).collect(),
                active_sheet: d.sheet_index() as u32,
                max_row: used.map_or(0, |u| u.end.row),
                max_col: used.map_or(0, |u| u.end.col),
            }
        })
    }

    /// Widths of columns c0..=c1, in grid units (96 per inch; 0 for a hidden column).
    pub fn col_widths(&self, c0: u32, c1: u32) -> Vec<f32> {
        self.with(|s| {
            let Some(sh) = s.active().and_then(|d| d.wb.sheet(d.sheet_index())) else { return vec![64.0; (c1 - c0 + 1) as usize] };
            (c0..=c1).map(|c| sh.col_width(c)).collect()
        })
    }

    pub fn row_heights(&self, r0: u32, r1: u32) -> Vec<f32> {
        self.with(|s| {
            let Some(sh) = s.active().and_then(|d| d.wb.sheet(d.sheet_index())) else { return vec![20.0; (r1 - r0 + 1) as usize] };
            (r0..=r1).map(|r| sh.row_height(r)).collect()
        })
    }

    /// The non-empty or styled cells in rows r0..=r1 and columns c0..=c1.
    pub fn viewport(&self, r0: u32, c0: u32, r1: u32, c1: u32) -> Vec<CellView> {
        self.with(|s| {
            let mut out = Vec::new();
            let Some(d) = s.active() else { return out };
            let wb = &d.wb;
            let si = d.sheet_index();
            let Some(sh) = wb.sheet(si) else { return out };
            let mut cf = gridcraft_engine::cf::CfCache::new();
            for row in r0..=r1 {
                for col in c0..=c1 {
                    let at = CellRef { row, col };
                    let merge = sh.merge_at(at);
                    let hidden_by_merge = merge.is_some_and(|m| m.start != at);
                    let Some(cell) = sh.cell(at) else {
                        if let Some(m) = merge.filter(|m| m.start == at) {
                            out.push(blank(row, col, m.end.row - m.start.row + 1, m.end.col - m.start.col + 1));
                        }
                        continue;
                    };
                    let st = wb.styles.get(cell.style);
                    let mut text = display::cell_text(wb, sh, at);
                    let mut fill = if matches!(st.fill.pattern, gridcraft_engine::model::style::PatternType::None) { -1 } else { rgb(&st.fill.fg, &wb.theme) };
                    let b = &st.borders;
                    let has_border = !(b.left.is_none() && b.right.is_none() && b.top.is_none() && b.bottom.is_none());
                    let look = cf.look(wb, si, at);
                    let (mut bold, mut italic, mut color) = (st.font.bold, st.font.italic, rgb(&st.font.color, &wb.theme));
                    let (mut bar, mut bar_color, mut icon_set, mut icon) = (-1.0f32, -1, String::new(), 0u32);
                    if let Some(l) = &look {
                        if let Some(ds) = &l.style {
                            if ds.font.bold { bold = true; }
                            if ds.font.italic { italic = true; }
                            if !matches!(ds.font.color, gridcraft_engine::model::style::Color::Auto) { color = rgb(&ds.font.color, &wb.theme); }
                            if !matches!(ds.fill.pattern, gridcraft_engine::model::style::PatternType::None) {
                                let c = if matches!(ds.fill.bg, gridcraft_engine::model::style::Color::Auto) { &ds.fill.fg } else { &ds.fill.bg };
                                fill = rgb(c, &wb.theme);
                            }
                        }
                        if let Some([r, g, bl]) = l.scale_fill { fill = ((r as i32) << 16) | ((g as i32) << 8) | bl as i32; }
                        if let Some((f, [r, g, bl], _)) = l.bar { bar = f; bar_color = ((r as i32) << 16) | ((g as i32) << 8) | bl as i32; }
                        if let Some((set, i)) = &l.icon { icon_set = set.clone(); icon = *i as u32; }
                        if l.hide_value { text.clear(); }
                    }
                    if text.is_empty() && fill == -1 && merge.is_none() && !has_border && bar < 0.0 && icon_set.is_empty() {
                        continue;
                    }
                    let align = match st.align.h {
                        HAlign::Left | HAlign::Fill | HAlign::Justify | HAlign::Distributed => "l",
                        HAlign::Center | HAlign::CenterAcross => "c",
                        HAlign::Right => "r",
                        HAlign::General => match cell.value {
                            Value::Number(_) => "r",
                            Value::Bool(_) | Value::Error(_) => "c",
                            _ => "l",
                        },
                    };
                    let valign = match st.align.v {
                        VAlign::Top => "t",
                        VAlign::Center => "m",
                        _ => "b",
                    };
                    let (rs, cs) = merge.filter(|m| m.start == at).map_or((1, 1), |m| (m.end.row - m.start.row + 1, m.end.col - m.start.col + 1));
                    out.push(CellView {
                        row,
                        col,
                        text,
                        bold,
                        italic,
                        underline: !matches!(st.font.underline, Underline::None),
                        strike: st.font.strike,
                        font_size: st.font.size,
                        color,
                        fill,
                        align: align.into(),
                        valign: valign.into(),
                        wrap: st.align.wrap,
                        row_span: rs,
                        col_span: cs,
                        hidden_by_merge,
                        border_left: side(&b.left, &wb.theme),
                        border_right: side(&b.right, &wb.theme),
                        border_top: side(&b.top, &wb.theme),
                        border_bottom: side(&b.bottom, &wb.theme),
                        bar,
                        bar_color,
                        icon_set,
                        icon,
                    });
                }
            }
            out
        })
    }

    /// The active cell's format, for the toolbar's on/off states.
    pub fn format_state(&self) -> FormatState {
        self.with(|s| {
            let def = FormatState { bold: false, italic: false, underline: false, strike: false, wrap: false, align: "g".into(), font_name: String::new(), font_size: 11.0, num_fmt: "General".into() };
            let Some(d) = s.active() else { return def };
            let Some(sh) = d.wb.sheet(d.sheet_index()) else { return def };
            let st = sh.cell(d.selection.active).map(|c| d.wb.styles.get(c.style).clone()).unwrap_or_default();
            FormatState {
                bold: st.font.bold,
                italic: st.font.italic,
                underline: !matches!(st.font.underline, Underline::None),
                strike: st.font.strike,
                wrap: st.align.wrap,
                align: match st.align.h {
                    HAlign::Left => "l",
                    HAlign::Center => "c",
                    HAlign::Right => "r",
                    _ => "g",
                }
                .into(),
                font_name: st.font.name.clone(),
                font_size: st.font.size,
                num_fmt: st.num_fmt.as_str().to_string(),
            }
        })
    }

    /// The charts and pictures on the active sheet, with their place in sheet pixels.
    pub fn objects(&self) -> Vec<SheetObject> {
        self.with(|s| {
            let Some(d) = s.active() else { return vec![] };
            let Some(sh) = d.wb.sheet(d.sheet_index()) else { return vec![] };
            let pt = 96.0 / 72.0;
            let place = |kind: &str, i: usize, a: &gridcraft_engine::model::Anchor| SheetObject {
                kind: kind.into(),
                index: i as u32,
                row: a.cell.row,
                col: a.cell.col,
                dx: a.dx * pt,
                dy: a.dy * pt,
                width: a.width * pt,
                height: a.height * pt,
            };
            let mut out: Vec<SheetObject> = sh.images.iter().enumerate().map(|(i, im)| place("image", i, &im.anchor)).collect();
            out.extend(sh.charts.iter().enumerate().map(|(i, c)| place("chart", i, &c.anchor)));
            out
        })
    }

    /// A picture's encoded bytes (PNG, JPEG…).
    pub fn image_bytes(&self, index: u32) -> Vec<u8> {
        self.with(|s| {
            s.active()
                .and_then(|d| d.wb.sheet(d.sheet_index()).and_then(|sh| sh.images.get(index as usize).map(|im| im.data.as_ref().clone())))
                .unwrap_or_default()
        })
    }

    /// A chart's drawing, in points over its own width × height.
    pub fn chart_ops(&self, index: u32) -> Vec<DrawOp> {
        self.with(|s| {
            let Some(d) = s.active() else { return vec![] };
            let si = d.sheet_index();
            let Some(ch) = d.wb.sheet(si).and_then(|sh| sh.charts.get(index as usize)) else { return vec![] };
            let data = gridcraft_chart::resolve(&d.wb, si, ch);
            let prims = gridcraft_chart::render(ch, &data, ch.anchor.width.min(4096.0), ch.anchor.height.min(4096.0), &gridcraft_chart::ApproxMeasure);
            draw_ops(&prims)
        })
    }

    /// Copies (or cuts) the selection; returns the text for the system clipboard.
    pub fn copy(&self, cut: bool) -> Result<String, KhitKrubError> {
        let id = if cut { "edit.cut" } else { "edit.copy" };
        self.with(|s| s.execute(id, json!({})).map(|r| r["text"].as_str().unwrap_or_default().to_string()).map_err(failed))
    }

    /// Pastes at the selection: the app's own copy (formats and formulas) when `text` is what it
    /// copied, else the system clipboard's text (tab-separated rows).
    pub fn paste(&self, text: Option<String>) -> Result<(), KhitKrubError> {
        let p = match text {
            Some(t) => json!({"text": t}),
            None => json!({}),
        };
        self.with(|s| s.execute("edit.paste", p).map(|_| ()).map_err(failed))
    }
}

fn blank(row: u32, col: u32, rs: u32, cs: u32) -> CellView {
    CellView {
        row,
        col,
        text: String::new(),
        bold: false,
        italic: false,
        underline: false,
        strike: false,
        font_size: 11.0,
        color: -1,
        fill: -1,
        align: "l".into(),
        valign: "b".into(),
        wrap: false,
        row_span: rs,
        col_span: cs,
        hidden_by_merge: false,
        border_left: NO_BORDER,
        border_right: NO_BORDER,
        border_top: NO_BORDER,
        border_bottom: NO_BORDER,
        bar: -1.0,
        bar_color: -1,
        icon_set: String::new(),
        icon: 0,
    }
}

/// "A", "B", … "AA" for a 0-based column.
#[uniffi::export]
pub fn column_name(col: u32) -> String {
    let a1 = CellRef { row: 0, col }.a1();
    a1.trim_end_matches(|c: char| c.is_ascii_digit()).to_string()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn set_read_save_roundtrip() {
        let d = KhitKrubDocument::new_blank();
        d.set_cell(0, 0, "2".into()).unwrap();
        d.set_cell(1, 0, "=A1*21".into()).unwrap();
        d.set_cell(2, 0, "สวัสดีครับ".into()).unwrap();
        let v = d.viewport(0, 0, 5, 5);
        assert_eq!(v.iter().find(|c| c.row == 1).unwrap().text, "42");
        assert_eq!(d.edit_text(1, 0), "=A1*21");
        d.select(0, 0, 0, 0).unwrap();
        d.execute("home.bold".into(), "{}".into()).unwrap();
        assert!(d.format_state().bold);
        d.select(0, 0, 2, 0).unwrap();
        assert!(d.copy(false).unwrap().contains("สวัสดีครับ"));
        let bytes = d.save("book.xlsx".into(), true).unwrap();
        assert!(!d.info().dirty);
        let e = KhitKrubDocument::open("book.xlsx".into(), bytes, None).unwrap();
        assert_eq!(e.viewport(2, 0, 2, 0)[0].text, "สวัสดีครับ");
        assert_eq!(column_name(27), "AB");
        d.execute("edit.undo".into(), "{}".into()).unwrap();
    }

    #[test]
    fn sample_has_chart_borders_and_cf() {
        let d = KhitKrubDocument::new_sample("thai".into()).unwrap();
        let objs = d.objects();
        let chart = objs.iter().find(|o| o.kind == "chart").expect("the Thai sample has a chart");
        assert!(chart.width > 10.0);
        let ops = d.chart_ops(chart.index);
        assert!(ops.iter().any(|o| o.kind == "text"));
        assert!(ops.iter().any(|o| o.kind == "rect" || o.kind == "polygon" || o.kind == "wedge"));
        let v = d.viewport(0, 0, 40, 12);
        assert!(v.iter().any(|c| c.bar >= 0.0 || c.icon_set.len() > 0 || c.fill >= 0), "conditional formats show");
        d.set_cell(5, 5, "x".into()).unwrap();
        d.select(5, 5, 5, 5).unwrap();
        d.execute("home.borders".into(), r#"{"preset":"all"}"#.into()).unwrap();
        let c = d.viewport(5, 5, 5, 5);
        assert!(c[0].border_top.width > 0.0 && c[0].border_left.width > 0.0);
    }
}
