import { useEffect, useRef, useState } from 'react';
import { init, use as registerChartParts } from 'echarts/core';
import { BarChart } from 'echarts/charts';
import { GridComponent } from 'echarts/components';
import { SVGRenderer } from 'echarts/renderers';
import { palette } from './palette';

registerChartParts([BarChart, GridComponent, SVGRenderer]);

export default function ImportValidationChart({
  valid,
  info,
  errors,
}: {
  valid: number;
  info: number;
  errors: number;
}) {
  const container = useRef<HTMLDivElement>(null);
  const [svg, setSvg] = useState('');
  useEffect(() => {
    if (!container.current || typeof ResizeObserver === 'undefined') return;
    const node = container.current;
    const values = [valid, info, errors].map((value) =>
      Number.isSafeInteger(value) && value >= 0 && value <= 5000 ? value : 0,
    );
    const render = () => {
      const width = Math.max(200, Math.floor(node.clientWidth));
      const chart = init(null, undefined, { renderer: 'svg', ssr: true, width, height: 180 });
      try {
        chart.setOption({
          animation: false,
          textStyle: { color: palette.text },
          grid: { left: 90, right: 35, top: 12, bottom: 28 },
          xAxis: {
            type: 'value',
            minInterval: 1,
            axisLabel: { color: palette.muted },
            splitLine: { lineStyle: { color: palette.line } },
          },
          yAxis: {
            type: 'category',
            data: ['Valide', 'Informative', 'Errori'],
            inverse: true,
            axisTick: { show: false },
            axisLine: { show: false },
          },
          series: [
            {
              type: 'bar',
              barMaxWidth: 22,
              label: { show: true, position: 'right', color: palette.text },
              data: values.map((value, index) => ({
                value,
                itemStyle: {
                  color: [palette.primary, palette.secondary, palette.error][index],
                  borderRadius: [0, 4, 4, 0],
                },
              })),
            },
          ],
        });
        // Etichette fisse e soli conteggi validati: nessun testo bancario nel markup generato.
        // SVG statico senza style inline, compatibile con la CSP stretta dell'app.
        const document = new DOMParser().parseFromString(chart.renderToSVGString(), 'image/svg+xml');
        document.querySelectorAll('style,script,foreignObject').forEach((element) => element.remove());
        document.querySelectorAll('[style]').forEach((element) => element.removeAttribute('style'));
        setSvg(new XMLSerializer().serializeToString(document.documentElement));
      } finally {
        chart.dispose();
      }
    };
    render();
    const observer = new ResizeObserver(render);
    observer.observe(node);
    return () => observer.disconnect();
  }, [valid, info, errors]);
  return (
    <div
      ref={container}
      className="validation-chart"
      role="img"
      aria-label={`Esito righe: ${valid} valide, ${info} informative, ${errors} con errori`}
      dangerouslySetInnerHTML={{ __html: svg }}
    />
  );
}
