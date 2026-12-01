import { readFileSync } from "node:fs";
import path from "node:path";
import { deflateRawSync } from "node:zlib";
import { describe, expect, it } from "vitest";
import { Unreadable, readSpreadsheet } from "@/lib/spreadsheet";

// The app's own test files (app/src/test/resources/cardtrader).
const resource = (name: string) => new Uint8Array(readFileSync(path.join(__dirname, "..", "..", "app", "src", "test", "resources", "cardtrader", name)));

/** A zip of these parts, each deflated or stored: a minimal .xlsx. */
function zipFile(parts: { name: string; body: Buffer; deflate?: boolean }[]): Uint8Array {
  const out: Buffer[] = [];
  const central: Buffer[] = [];
  let at = 0;
  for (const part of parts) {
    const name = Buffer.from(part.name, "utf8");
    const method = part.deflate ? 8 : 0;
    const data = part.deflate ? deflateRawSync(part.body) : part.body;
    const local = Buffer.alloc(30);
    local.writeUInt32LE(0x04034b50, 0);
    local.writeUInt16LE(20, 4);
    local.writeUInt16LE(0x0800, 6); // UTF-8 names
    local.writeUInt16LE(method, 8);
    local.writeUInt32LE(data.length, 18);
    local.writeUInt32LE(part.body.length, 22);
    local.writeUInt16LE(name.length, 26);
    const dir = Buffer.alloc(46);
    dir.writeUInt32LE(0x02014b50, 0);
    dir.writeUInt16LE(20, 4);
    dir.writeUInt16LE(20, 6);
    dir.writeUInt16LE(0x0800, 8);
    dir.writeUInt16LE(method, 10);
    dir.writeUInt32LE(data.length, 20);
    dir.writeUInt32LE(part.body.length, 24);
    dir.writeUInt16LE(name.length, 28);
    dir.writeUInt32LE(at, 42);
    central.push(dir, name);
    out.push(local, name, data);
    at += local.length + name.length + data.length;
  }
  const cd = Buffer.concat(central);
  const eocd = Buffer.alloc(22);
  eocd.writeUInt32LE(0x06054b50, 0);
  eocd.writeUInt16LE(parts.length, 8);
  eocd.writeUInt16LE(parts.length, 10);
  eocd.writeUInt32LE(cd.length, 12);
  eocd.writeUInt32LE(at, 16);
  return new Uint8Array(Buffer.concat([...out, cd, eocd]));
}

/** A new Excel file holding just this sheet body. */
const xlsx = (body: string, deflate = true) =>
  zipFile([{ name: "xl/worksheets/sheet1.xml", body: Buffer.from(`<worksheet><sheetData>${body}</sheetData></worksheet>`), deflate }]);

describe("spreadsheets (the app's Spreadsheet.kt)", () => {
  const header = [
    "Game", "Set Released At", "Set Name", "Set Code", "Item Name", "Price in EUR Cents", "Quantity", "Condition",
    "Language", "Foil/Reverse", "Signed", "Altered", "First Edition", "Collector Number",
  ];

  it("reads old Excel files", () => {
    const rows = readSpreadsheet(resource("order_sample.xls"));
    expect(rows[0]).toEqual(header);
    expect(rows).toHaveLength(11);
    expect(rows[1]).toEqual(["Magic: the Gathering", "2026-04-24", "Secrets of Strixhaven", "SOS", "Echocasting Symposium", "231", "1", "Near Mint", "en", "0", "0", "0", "", "044"]);
    expect(rows[4][13]).toBe("T 04/02");
  });

  it("reads new Excel files the same way", () => {
    expect(readSpreadsheet(resource("order_sample.xlsx"))).toEqual(readSpreadsheet(resource("order_sample.xls")));
  });

  it("reads strings spread over several records", () => {
    const rows = readSpreadsheet(resource("big.xls"));
    expect(rows).toHaveLength(601);
    for (let i = 1; i <= 600; i++) {
      expect(rows[i][0]).toBe(`Lórien Revealed ☆ ${String(i).padStart(4, "0")} ${"x".repeat(i % 37)}`.trim());
      expect(rows[i][1]).toBe(String(i));
    }
  });

  it("reads CSV too", () => {
    expect(readSpreadsheet(new TextEncoder().encode("Item Name,Set Code,Collector Number\nBrainstorm,ICE,61\n"))[1]).toEqual(["Brainstorm", "ICE", "61"]);
  });

  it("reads a small sheet of my own making", () => {
    const rows = readSpreadsheet(xlsx('<row r="1"><c r="A1"><v>1</v></c><c r="B1" t="inlineStr"><is><t>Brainstorm</t></is></c></row>'));
    expect(rows).toEqual([["1", "Brainstorm"]]);
  });

  describe("size caps", () => {
    it("refuses a new Excel file that unpacks past the part limit", () => {
      const spaces = Buffer.alloc(51 * 1024 * 1024, 0x20);
      const body = Buffer.concat([
        Buffer.from('<worksheet><sheetData><row r="1"><c r="A1" t="inlineStr"><is><t>'),
        spaces,
        Buffer.from("</t></is></c></row></sheetData></worksheet>"),
      ]);
      const file = zipFile([{ name: "xl/worksheets/sheet1.xml", body, deflate: true }]);
      expect(file.length).toBeLessThan(1024 * 1024);
      expect(() => readSpreadsheet(file)).toThrow(Unreadable);
    });

    it("refuses a sheet with a cell far down", () => {
      expect(() => readSpreadsheet(xlsx('<row r="99999999"><c r="A99999999"><v>1</v></c></row>'))).toThrow(Unreadable);
    });

    it("refuses a sheet with a cell far to the right", () => {
      expect(() => readSpreadsheet(xlsx('<row r="1"><c r="ZZZZZ1"><v>1</v></c></row>'))).toThrow(Unreadable);
    });

    it("refuses an old Excel file whose Workbook claims more bytes than the file holds", () => {
      const file = Buffer.from(resource("order_sample.xls"));
      const entry = file.indexOf(Buffer.from("Workbook", "utf16le"));
      file.writeInt32LE(0x7fffffff, entry + 0x78); // the Workbook's size in the directory
      expect(() => readSpreadsheet(file)).toThrow(Unreadable);
    });
  });
});
