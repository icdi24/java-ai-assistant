import React, { useEffect, useRef } from 'react';
import { X, BookOpen } from 'lucide-react';
import type { CourseDocument } from '../types';

interface Props {
  open: boolean;
  material: CourseDocument | null;
  highlightChapter: string | null;
  onClose: () => void;
}

export const MaterialViewerDrawer: React.FC<Props> = ({
  open,
  material,
  highlightChapter,
  onClose,
}) => {
  const highlightedRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    if (open && highlightChapter && highlightedRef.current) {
      highlightedRef.current.scrollIntoView({ behavior: 'smooth', block: 'center' });
    }
  }, [open, highlightChapter]);

  if (!open) return null;

  return (
    <div className="fixed inset-0 z-50 flex justify-end bg-slate-900/40 backdrop-blur-xs">
      <div className="w-full max-w-lg bg-white h-full shadow-2xl flex flex-col">
        <div className="px-5 py-4 border-b border-slate-200 flex items-center justify-between">
          <div className="flex items-center gap-2">
            <BookOpen className="w-5 h-5 text-indigo-600" />
            <div>
              <h3 className="font-semibold text-sm text-slate-900">
                {material?.title || '课程资料原文对照'}
              </h3>
              <p className="text-[11px] text-slate-500">
                {material?.fileName} · 共 {material?.chapters.length || 0} 章 ·{' '}
                {material?.largeDocument ? '大文档 BM25 检索模式' : '小文档全量结构化注入模式'}
              </p>
            </div>
          </div>
          <button type="button" onClick={onClose} className="p-1.5 rounded-lg hover:bg-slate-100">
            <X className="w-4 h-4 text-slate-500" />
          </button>
        </div>

        <div className="flex-1 overflow-y-auto p-5 space-y-4">
          {material?.chapters.map((ch) => {
            const isHighlighted =
              highlightChapter &&
              (ch.fullTitle === highlightChapter ||
                ch.fullTitle.includes(highlightChapter) ||
                highlightChapter.includes(ch.chapterLabel));
            return (
              <div
                key={ch.chapterNumber}
                ref={isHighlighted ? highlightedRef : null}
                className={`p-4 rounded-xl border transition ${
                  isHighlighted
                    ? 'border-indigo-500 bg-indigo-50/70 ring-2 ring-indigo-200'
                    : 'border-slate-200 bg-slate-50/50'
                }`}
              >
                <div className="flex items-center justify-between mb-2">
                  <span className="font-semibold text-sm text-slate-900">{ch.fullTitle}</span>
                  <span className="text-[10px] font-mono text-slate-400">
                    L{ch.startLine}-L{ch.endLine}
                  </span>
                </div>
                <ul className="space-y-1.5 text-xs text-slate-700 list-disc pl-4">
                  {ch.points.map((pt, i) => (
                    <li key={i} className="leading-relaxed">
                      {pt}
                    </li>
                  ))}
                </ul>
              </div>
            );
          })}
        </div>
      </div>
    </div>
  );
};
