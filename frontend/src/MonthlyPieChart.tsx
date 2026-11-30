import { useEffect, useRef, useState, type MouseEvent, type KeyboardEvent } from 'react';
import { init, use } from 'echarts/core';
import { PieChart } from 'echarts/charts';
import { SVGRenderer } from 'echarts/renderers';
import type { SummarySlice, BankOperationType } from './api';
import { summarySliceStyle, sliceOperationType, operationLabels } from './summarySliceStyle';

use([PieChart, SVGRenderer]);
export const merchantColors = ['#1A5352', '#8EAE85', '#EFB04F', '#527F9A', '#B77B69', '#8B7397', '#69766B', '#B1A15F'];
export default function MonthlyPieChart({ slices, selectedType, onSelect, merchant = false, selectedIndex, onSliceSelect }: {
  slices: SummarySlice[]; selectedType?: BankOperationType | null; onSelect?: (type: BankOperationType) => void;
  merchant?: boolean; selectedIndex?: number; onSliceSelect?: (index: number) => void;
}) {
  const container = useRef<HTMLDivElement>(null);
  const [svg, setSvg] = useState('');
  useEffect(() => {
    if (!container.current || typeof ResizeObserver === 'undefined') return;
    const node = container.current;
    const render = () => {
      const chart = init(null, undefined, { renderer: 'svg', ssr: true, width: Math.max(200, node.clientWidth), height: Math.max(280, node.clientHeight || 460) });
      try {
        chart.setOption({ animation: false,
          series: [{ type: 'pie', radius: '88%', stillShowZeroSum: false, silent: true, label: { show: false },
            data: slices.map((slice, index) => ({ name: `Voce ${index + 1}`, itemStyle: { color: merchant ? merchantColors[index % merchantColors.length] : summarySliceStyle(slice.label).color },
              value: Number.isSafeInteger(slice.weight) && slice.weight >= 0 && slice.weight <= 1_000_000 ? slice.weight : 0 })) }],
        });
        // Only bounded display weights and fixed labels enter the SVG, never bank text or monetary arithmetic.
        const document = new DOMParser().parseFromString(chart.renderToSVGString(), 'image/svg+xml');
        document.querySelectorAll('style,script,foreignObject').forEach(element => element.remove());
        document.querySelectorAll('[style]').forEach(element => element.removeAttribute('style'));
        if (onSliceSelect) for (const path of document.querySelectorAll('path[ecmeta_data_index]')) {
          const index = Number(path.getAttribute('ecmeta_data_index'));
          if (!Number.isInteger(index) || !slices[index]) continue;
          path.setAttribute('data-slice-index', String(index)); path.setAttribute('role', 'button'); path.setAttribute('tabindex', '0');
          path.setAttribute('aria-label', `Filtra categoria ${index + 1}`); path.setAttribute('aria-pressed', String(selectedIndex === index));
        }
        if (onSelect) for (const slice of slices) {
          const type = sliceOperationType(slice), color = summarySliceStyle(slice.label).color.toUpperCase();
          for (const path of document.querySelectorAll('path')) {
            if (path.getAttribute('fill')?.toUpperCase() !== color) continue;
            path.setAttribute('data-operation-type', type);
            path.setAttribute('role', 'button'); path.setAttribute('tabindex', '0');
            path.setAttribute('aria-label', `Filtra ${operationLabels[type]}`);
            path.setAttribute('aria-pressed', String(selectedType === type));
          }
        }
        setSvg(new XMLSerializer().serializeToString(document.documentElement));
      } finally { chart.dispose(); }
    };
    render();
    const observer = new ResizeObserver(render); observer.observe(node);
    return () => observer.disconnect();
  }, [slices, selectedType, onSelect, merchant, selectedIndex, onSliceSelect]);
  function select(event: MouseEvent<HTMLDivElement> | KeyboardEvent<HTMLDivElement>) {
    if (onSliceSelect) {
      const target = event.target instanceof Element ? event.target.closest('[data-slice-index]') : null;
      if (target) { const index = Number(target.getAttribute('data-slice-index')); if (Number.isInteger(index) && slices[index]) onSliceSelect(index); }
      return;
    }
    if (!onSelect) return;
    const target = event.target instanceof Element ? event.target.closest('[data-operation-type]') : null;
    const type = target?.getAttribute('data-operation-type');
    if (type && Object.hasOwn(operationLabels, type)) onSelect(type as BankOperationType);
  }
  return <div ref={container} className="monthly-pie" role={onSelect || onSliceSelect ? 'group' : 'img'} aria-label="Ripartizione delle uscite del periodo"
    onClick={select} onKeyDown={event => { if (event.key === 'Enter' || event.key === ' ') { event.preventDefault(); select(event); } }}
    dangerouslySetInnerHTML={{ __html: svg }} />;
}
