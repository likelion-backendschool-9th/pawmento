import type { LegalBlock, LegalDocument } from "../legalDocument";
import { LegalBackButton } from "./LegalBackButton";
import styles from "./LegalDocumentView.module.css";

// 약관 데이터(문장·번호 목록·표)를 그대로 그린다. 서비스·개인정보·위치정보 약관이 함께 쓴다 (#506 작업 순서 6)
export function LegalDocumentView({ doc }: { doc: LegalDocument }) {
  return (
    <main className={styles.page}>
      <LegalBackButton />
      <h1>{doc.title}</h1>
      <p className={styles.meta}>
        버전 {doc.version} · 공고일 {doc.announcedOn} · 시행일 {doc.effectiveOn}
      </p>
      {doc.sections.map((section) => (
        <section key={section.title}>
          <h2>{section.title}</h2>
          {section.blocks.map((block, index) => (
            <Block key={index} block={block} />
          ))}
        </section>
      ))}
    </main>
  );
}

function Block({ block }: { block: LegalBlock }) {
  if (block.kind === "paragraph") return <p>{block.text}</p>;
  if (block.kind === "list") {
    return (
      <ol className={styles.list}>
        {block.items.map((item) => (
          <li key={item}>{item}</li>
        ))}
      </ol>
    );
  }
  return (
    <div className={styles.tableWrap}>
      <table>
        <thead>
          <tr>
            {block.head.map((cell) => (
              <th key={cell} scope="col">
                {cell}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {block.rows.map((row) => (
            <tr key={row[0]}>
              {row.map((cell, index) => (
                <td key={index}>{cell}</td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
