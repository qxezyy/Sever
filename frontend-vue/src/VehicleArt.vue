<script setup>
defineProps({ type: { type: String, default: 'CAR' } })
</script>
<template>
  <svg v-if="type === 'CAR' || type === 'TRUCK'" class="vehicle-art" viewBox="0 0 300 130" role="img" :aria-label="type === 'TRUCK' ? 'Грузовой фургон' : 'Легковой автомобиль'">
    <ellipse cx="154" cy="111" rx="127" ry="10" fill="currentColor" opacity=".09" />
    <template v-if="type === 'TRUCK'">
      <path d="M27 31Q27 20 39 20H172V99H27Z" fill="#dbe7f4" />
      <path d="M172 47H227L260 77V99H172Z" fill="#2870ed" />
      <path d="M185 53H222L243 76H185Z" fill="#b9e1f2" />
      <path d="M36 31H158V87H36Z" fill="#f0f5fc" />
      <path d="M69 60H126M109 44L127 60L109 76" stroke="#2870ed" stroke-width="9" fill="none" />
      <path d="M174 87H263V101H174Z" fill="#1b4f91" /><rect x="246" y="81" width="13" height="8" rx="3" fill="#ffd688" />
    </template>
    <template v-else>
      <path d="M30 79L63 69L99 36H178L215 68L267 78L275 100H26Z" fill="#2870ed" />
      <path d="M105 43H137V68H78Z M146 43H175L203 68H146Z" fill="#b9e1f2" />
      <path d="M26 88H276V101H26Z" fill="#1b4f91" /><path d="M36 76H58V83H33Z M247 79H267V86H251Z" fill="#ffe6ae" />
      <rect x="148" y="75" width="15" height="3" rx="1.5" fill="#b9d2ff" />
    </template>
    <circle cx="74" cy="99" r="19" fill="#20334c" /><circle cx="74" cy="99" r="9" fill="#c8d6e4" />
    <circle cx="225" cy="99" r="19" fill="#20334c" /><circle cx="225" cy="99" r="9" fill="#c8d6e4" />
  </svg>
  <svg v-else class="vehicle-art" viewBox="0 0 300 130" role="img" :aria-label="type === 'BICYCLE' ? 'Велокурьер' : 'Пеший курьер'">
    <ellipse cx="150" cy="115" rx="100" ry="8" fill="currentColor" opacity=".08" />
    <g v-if="type === 'BICYCLE'" fill="none" stroke-linecap="round" stroke-linejoin="round">
      <circle cx="85" cy="90" r="25" stroke="#20334c" stroke-width="6" /><circle cx="214" cy="90" r="25" stroke="#20334c" stroke-width="6" />
      <path d="M85 90L115 47L151 90H85L127 63H191L214 90M185 47H202M190 48L184 30H174" stroke="#2870ed" stroke-width="7" />
      <path d="M108 42H131" stroke="#20334c" stroke-width="7" /><rect x="128" y="18" width="40" height="34" rx="5" fill="#ffba75" stroke="none" />
    </g>
    <g v-else stroke="#2870ed" stroke-width="13" stroke-linecap="round" fill="none">
      <circle cx="157" cy="20" r="13" fill="#20334c" stroke="none" /><path d="M152 43L143 74L121 105M145 73L176 105M152 45L179 67L194 51M149 45L123 58" />
      <rect x="96" y="32" width="36" height="37" rx="5" fill="#ffba75" stroke="none" />
    </g>
  </svg>
</template>
