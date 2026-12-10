export const LINKS_LICENCAS = {
  'CC BY-SA 4.0': 'https://creativecommons.org/licenses/by-sa/4.0/',
  CC0: 'https://creativecommons.org/publicdomain/zero/1.0/',
} as const;

type CreditoImagem = {
  produto: string;
  miniatura: string;
  autor: string;
  licenca: keyof typeof LINKS_LICENCAS;
  origem: string;
};

// Gerado a partir de .agentes/fotos/reais/creditos.json e da carga de mídias em import-b.sql.
export const CREDITOS_IMAGENS: readonly CreditoImagem[] = [
  {
    produto: 'DJI Mini 4 Pro',
    miniatura: '/midias/arquivos/3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d24.webp',
    autor: 'Jacek Halicki',
    licenca: 'CC BY-SA 4.0',
    origem: 'https://commons.wikimedia.org/wiki/File:2024_Dron_DJI_Mini_4_Pro_(01).jpg',
  },
  {
    produto: 'DJI Mini 4 Pro',
    miniatura: '/midias/arquivos/3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d25.webp',
    autor: 'Jacek Halicki',
    licenca: 'CC BY-SA 4.0',
    origem: 'https://commons.wikimedia.org/wiki/File:2024_Dron_DJI_Mini_4_Pro_(04).jpg',
  },
  {
    produto: 'DJI Mini 4 Pro',
    miniatura: '/midias/arquivos/3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d26.webp',
    autor: 'Jacek Halicki',
    licenca: 'CC BY-SA 4.0',
    origem: 'https://commons.wikimedia.org/wiki/File:2024_Dron_DJI_Mini_4_Pro_(12).jpg',
  },
  {
    produto: 'DJI Mini 4 Pro',
    miniatura: '/midias/arquivos/3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d27.webp',
    autor: 'Jacek Halicki',
    licenca: 'CC BY-SA 4.0',
    origem: 'https://commons.wikimedia.org/wiki/File:2024_Dron_DJI_Mini_4_Pro_(13).jpg',
  },
  {
    produto: 'DJI Mavic Air 2',
    miniatura: '/midias/arquivos/3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d28.webp',
    autor: 'Bwag',
    licenca: 'CC BY-SA 4.0',
    origem: 'https://commons.wikimedia.org/wiki/File:DJI_-_Drohne_Mavic_Air_2.JPG',
  },
  {
    produto: 'DJI Mavic Air 2',
    miniatura: '/midias/arquivos/3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d29.webp',
    autor: 'Bwag',
    licenca: 'CC BY-SA 4.0',
    origem: 'https://commons.wikimedia.org/wiki/File:DJI_-_Drohne_Mavic_Air_2_(b).JPG',
  },
  {
    produto: 'DJI Mavic 2 Pro',
    miniatura: '/midias/arquivos/3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d30.webp',
    autor: 'SimonWaldherr',
    licenca: 'CC BY-SA 4.0',
    origem: 'https://commons.wikimedia.org/wiki/File:DJI_Mavic_2_Pro_and_DJI_Mavic_Pro.jpg',
  },
  {
    produto: 'DJI Mavic 2 Pro',
    miniatura: '/midias/arquivos/3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d31.webp',
    autor: 'SimonWaldherr',
    licenca: 'CC BY-SA 4.0',
    origem: 'https://commons.wikimedia.org/wiki/File:DJI_Mavic_2_Pro_and_DJI_Mavic_Pro_(2).jpg',
  },
  {
    produto: 'DJI Phantom 3 Advanced',
    miniatura: '/midias/arquivos/3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d32.webp',
    autor: 'Jacek Halicki',
    licenca: 'CC BY-SA 4.0',
    origem: 'https://commons.wikimedia.org/wiki/File:2015_Dron_DJI_Phantom_3_Advanced.JPG',
  },
  {
    produto: 'DJI Phantom 3 Standard',
    miniatura: '/midias/arquivos/3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d33.webp',
    autor: 'Clemenspool',
    licenca: 'CC0',
    origem: 'https://commons.wikimedia.org/wiki/File:DJI_Phantom_3_Standard.jpg',
  },
  {
    produto: 'DJI Phantom 2 Vision+',
    miniatura: '/midias/arquivos/3f6c2a10-8b4e-4c1d-9a7e-0f1a2b3c4d34.webp',
    autor: 'Capricorn4049',
    licenca: 'CC BY-SA 4.0',
    origem: 'https://commons.wikimedia.org/wiki/File:DJI_Phantom_2_Vision%2B_V3_(2).jpg',
  },
];
