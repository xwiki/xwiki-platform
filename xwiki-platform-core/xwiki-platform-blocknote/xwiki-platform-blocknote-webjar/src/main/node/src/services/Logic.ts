/**
 * See the NOTICE file distributed with this work for additional
 * information regarding copyright ownership.
 *
 * This is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation; either version 2.1 of
 * the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this software; if not, write to the Free
 * Software Foundation, Inc., 51 Franklin St, Fifth Floor, Boston, MA
 * 02110-1301 USA, or see the FSF site: http://www.fsf.org.
 */
import { container } from "./container";
import { i18nResolver } from "./i18nResolver";
import XWikiBlockNote from "../components/XWikiBlockNote.vue";
import { createPinia } from "pinia";
import { createApp, reactive } from "vue";
import { createI18n } from "vue-i18n";
import type { DesignSystemLoader, SkinManager } from "@xwiki/platform-api";
import type { App } from "vue";
import type { I18n } from "vue-i18n";

type Data = {
  initialValue?: string;
  value?: string;
};

/**
 * Encapsulates the logic of a BlockNote instance, exposing the API that can be used to interact with it.
 */
export class Logic {
  private readonly _host: HTMLElement;
  private readonly _name?: string;
  private readonly _data: Data;
  private readonly _ready: Promise<Logic>;
  private _resolveReady?: (logic: Logic) => void;
  private readonly _i18nPromise: Promise<I18n>;
  private readonly _vueApp: App;
  private readonly _root: InstanceType<typeof XWikiBlockNote>;

  // eslint-disable-next-line max-statements
  constructor(
    host: HTMLElement,
    { designSystemLoader }: { designSystemLoader: DesignSystemLoader },
  ) {
    this._host = host;
    this._name = host.getAttribute("name") ?? host.id ?? host.dataset.name;
    this._data = reactive(this.parseDataFromHost());

    this._ready = new Promise((resolve) => {
      this._resolveReady = resolve;
    });

    // TODO: Until all the components are moved to the new client-side component manager, the design system loader
    // is resolved on the component manager side, then passed as a constant value to the Blocknote container. This
    // is working as long as the graph of components from the component manager does not need to inject components
    // from Blocknote's container.
    // The container is shared by all the BlockNote instances created on the page (e.g. when editing in-place multiple
    // times without reloading the page) and the design system loader can't be resolved anymore if it's bound twice
    // (ambiguous binding), so bind it only once.
    if (!container.isBound("DesignSystemLoader", { name: "xwiki" })) {
      container
        .bind("DesignSystemLoader")
        .toConstantValue(designSystemLoader)
        .whenNamed("xwiki");
    }

    const skinManager: SkinManager = container.get("SkinManager");

    const locale = document.documentElement.getAttribute("lang") || "en";
    const i18n = createI18n({ legacy: false, locale });
    this._i18nPromise = i18nResolver(i18n);

    // eslint-disable-next-line @typescript-eslint/no-this-alias
    const logic = this;
    this._vueApp = createApp(XWikiBlockNote, this._data)
      .mixin({
        mounted() {
          host.classList.remove("loading");
          logic._resolveReady?.(logic);
        },
      })
      .provide("logic", this)
      .provide("container", container)
      .use(createPinia())
      .use(i18n);

    skinManager.loadDesignSystem(this._vueApp, container);

    this._root = this._vueApp.mount(host) as InstanceType<
      typeof XWikiBlockNote
    >;
  }

  /**
   * @returns the name of the form field associated with this BlockNote instance; this is the key used to
   *            submit the edited content
   */
  get name(): string | undefined {
    return this._name;
  }

  /**
   * @returns the HTML Element that hosts this BlockNote instance
   */
  get host(): HTMLElement {
    return this._host;
  }

  /**
   * @returns the data managed by this BlockNote instance
   */
  data(): Data {
    this._data.value = this._root.updateValue();
    return this._data;
  }

  /**
   * @returns a promise that resolves when the BlockNote instance is ready
   */
  get ready(): Promise<Logic> {
    return this._ready;
  }

  /**
   * Returns a translation only once the translations have been loaded from the server.
   *
   * @param key - the translation key to translate
   * @param args - the arguments to pass to the translation function
   */
  async translate(key: string, ...args: unknown[]): Promise<string> {
    // Make sure that the translations are loaded from the server before translating.
    const i18n = await this._i18nPromise;
    // FIXME: This type assertion shouldn't be necessary but I haven't found a way to avoid it. Using the Key type from
    // vue-i18n doesn't help and, what's more strange, it fails to build even when calling i18n.global.t("some.key")
    return (i18n.global.t as (key: string, params: unknown[]) => string)(
      key,
      args,
    );
  }

  /**
   * Destroys this BlockNote instance, cleaning up any resources it holds.
   */
  destroy(): void {
    this._vueApp.unmount();
  }

  /**
   * @returns the data parsed from the host element
   */
  private parseDataFromHost(): Data {
    const data = Object.assign(
      this.getBaseConfig(),
      this._host.dataset.config ? JSON.parse(this._host.dataset.config) : {},
      {
        ...this._host.dataset,
      },
    );
    delete data.config;
    data.initialValue = data.value;
    return data;
  }

  /**
   * @returns the base configuration for all BlockNote instances on the page
   */
  private getBaseConfig(): Data {
    try {
      return JSON.parse(
        document.getElementById("blocknote-config")?.textContent ?? "{}",
      );
    } catch (e) {
      console.error("Failed to parse the base BlockNote configuration.", e);
      return {};
    }
  }
}
